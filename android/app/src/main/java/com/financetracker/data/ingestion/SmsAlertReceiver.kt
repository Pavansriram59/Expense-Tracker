package com.financetracker.data.ingestion

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.accounts.AccountSessions
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Ephemeral PDU fragment extracted from an incoming SMS broadcast; never persisted or logged. */
internal class SmsPart(
    val sender: String?,
    val body: String,
    val timestampMillis: Long,
)

/** Reassembled single logical message per sender, held strictly in memory. */
internal class AssembledSms(
    val sender: String?,
    val body: String,
    val timestampMillis: Long,
)

/** Concatenates multipart SMS PDUs grouped by sender without mixing fragments across senders. */
internal fun assembleMultipartMessages(parts: List<SmsPart>): List<AssembledSms> {
    if (parts.isEmpty()) return emptyList()
    val grouped = LinkedHashMap<String?, Pair<StringBuilder, Long>>()
    for (part in parts) {
        val existing = grouped[part.sender]
        if (existing == null) {
            grouped[part.sender] = StringBuilder(part.body) to part.timestampMillis
        } else {
            existing.first.append(part.body)
            grouped[part.sender] = existing.first to maxOf(existing.second, part.timestampMillis)
        }
    }
    return grouped.map { (sender, acc) -> AssembledSms(sender, acc.first.toString(), acc.second) }
}

/**
 * Guards real-time SMS ingestion on user opt-in, OS permission, and an active session.
 * Never throws on submission failures so staged encrypted observations wait for retry.
 */
internal suspend fun processIncomingSmsParts(
    parts: List<SmsPart>,
    autoScanEnabled: Boolean,
    permissionGranted: Boolean,
    restoreSession: suspend () -> AccountSession?,
    ingest: suspend (AccountSession, String?, String, Long) -> Boolean,
    submitPending: suspend (AccountSession) -> Int,
): Int {
    if (!autoScanEnabled || !permissionGranted || parts.isEmpty()) return 0
    val session = restoreSession() ?: return 0
    var staged = 0
    for (message in assembleMultipartMessages(parts)) {
        if (!isLikelyTransactionalSender(message.sender)) continue
        if (ingest(session, message.sender, message.body, message.timestampMillis)) {
            staged++
        }
    }
    if (staged > 0) {
        try {
            submitPending(session)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Encrypted candidate stays in Room for DailyIngestionSyncWorker or manual retry.
        }
    }
    return staged
}

/**
 * Receives incoming SMS broadcasts strictly when the user has opted in and granted `RECEIVE_SMS`.
 * Note: `RECEIVE_SMS` is a restricted permission under Google Play policy; see `AGENTS.md` §10.
 * Never logs or persists raw SMS bodies or sender addresses.
 */
@AndroidEntryPoint
class SmsAlertReceiver : BroadcastReceiver() {
    @Inject internal lateinit var preferences: SmsIngestionPreferences
    @Inject internal lateinit var sessions: AccountSessions
    @Inject internal lateinit var ingestion: SmsCandidateIngestion

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (!preferences.isAutoScanEnabled()) return
        val granted = context.checkSelfPermission(Manifest.permission.RECEIVE_SMS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return

        val parts = try {
            Telephony.Sms.Intents.getMessagesFromIntent(intent)?.mapNotNull { sms ->
                val body = sms?.messageBody ?: return@mapNotNull null
                SmsPart(sms.originatingAddress, body, sms.timestampMillis)
            }.orEmpty()
        } catch (_: Exception) {
            return
        }
        if (parts.isEmpty()) return

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                processIncomingSmsParts(
                    parts = parts,
                    autoScanEnabled = preferences.isAutoScanEnabled(),
                    permissionGranted = context.checkSelfPermission(Manifest.permission.RECEIVE_SMS) ==
                        PackageManager.PERMISSION_GRANTED,
                    restoreSession = {
                        sessions.restore()
                        sessions.active.value
                    },
                    ingest = ingestion::ingestIncoming,
                    submitPending = ingestion::submitPending,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Swallow unexpected runtime issues so BroadcastReceiver never crashes the app.
            } finally {
                pendingResult.finish()
            }
        }
    }
}
