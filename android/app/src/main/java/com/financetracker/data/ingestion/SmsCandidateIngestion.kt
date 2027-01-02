package com.financetracker.data.ingestion

import android.content.Context
import com.financetracker.data.local.AccountCipher
import com.financetracker.data.local.CachedSmsCandidate
import com.financetracker.data.local.FinanceDatabase
import com.financetracker.data.transactions.WireFacts
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.accounts.SessionExpired
import com.financetracker.domain.ingestion.SmsAlertParser
import com.financetracker.domain.ingestion.SmsFacts
import com.financetracker.domain.ingestion.SmsCandidateSync
import com.financetracker.domain.ingestion.SmsParseResult
import com.financetracker.domain.ingestion.SmsSyncResult
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.security.MessageDigest
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import retrofit2.Retrofit
import retrofit2.HttpException
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

/** Scan result suitable for a future caller without access to inbox text. */
internal sealed interface SmsImportResult {
    data object Unavailable : SmsImportResult
    data class Page(
        val staged: Int,
        val duplicates: Int,
        val skipped: Int,
        val malformed: Int,
        val next: InboxPosition?,
    ) : SmsImportResult
}

/** Process one ephemeral page and write only parsed facts through an atomic staging callback. */
internal suspend fun stageSmsPage(
    scan: InboxScan,
    parser: SmsAlertParser,
    insertIfAbsent: suspend (InboxPosition, SmsFacts) -> Boolean,
): SmsImportResult {
    if (scan !is InboxScan.Page) return SmsImportResult.Unavailable
    var staged = 0
    var duplicates = 0
    var skipped = 0
    var malformed = 0
    for (message in scan.messages) {
        if (!isLikelyTransactionalSender(message.address)) {
            skipped++
            continue
        }
        when (val parsed = message.body?.let(parser::parse) ?: SmsParseResult.Malformed) {
            is SmsParseResult.Parsed ->
                if (insertIfAbsent(message.position, parsed.facts)) staged++ else duplicates++
            SmsParseResult.Malformed -> malformed++
            SmsParseResult.Skipped -> skipped++
        }
    }
    return SmsImportResult.Page(staged, duplicates, skipped, malformed, scan.next)
}

/**
 * Computes a stable, content-free SHA-256 deduplication key from normalized facts so
 * real-time `SMS_RECEIVED` capture and 7-day inbox backfill map to the same candidate row.
 */
internal fun canonicalSmsFingerprint(
    installSeed: String,
    owner: String,
    facts: SmsFacts,
    receivedMillis: Long,
): String {
    val base = buildString {
        append(installSeed).append('|')
        append(owner).append('|')
        append(facts.amount).append('|')
        append(facts.currency).append('|')
        append(facts.direction.orEmpty()).append('|')
        append(facts.kind).append('|')
        append(facts.accountReference.orEmpty())
    }
    val discriminator = facts.externalReference?.takeIf { it.isNotBlank() }?.uppercase()
        ?: run {
            val minuteBucket = (facts.timestamp?.toEpochMilli() ?: receivedMillis) / 60_000L
            "${facts.merchant.orEmpty().trim().lowercase()}|$minuteBucket"
        }
    return digest("$base|$discriminator")
}

@Serializable
internal data class SmsCandidateDelivery(
    val namespace: String,
    @SerialName("message_id") val messageId: String,
    val confidence: String,
    val facts: WireFacts,
    val source: String,
)

@Serializable
internal data class SmsCandidateReceipt(val id: String)

internal interface SmsCandidateApi {
    @POST("transaction-candidates")
    suspend fun stage(
        @Header("Authorization") bearer: String,
        @Body delivery: SmsCandidateDelivery,
    ): SmsCandidateReceipt
}

private fun digest(input: String): String =
    MessageDigest.getInstance("SHA-256").digest(input.encodeToByteArray())
        .joinToString("") { byte -> "%02x".format(byte) }

/** Imports locally first; only an explicit submit transmits normalized, owner-scoped candidates. */
@Singleton
internal class SmsCandidateIngestion @Inject constructor(
    @ApplicationContext context: Context,
    private val inbox: DeviceSmsInbox,
    private val parser: SmsAlertParser,
    database: FinanceDatabase,
    private val cipher: AccountCipher,
    retrofit: Retrofit,
) : SmsCandidateSync {
    private val dao = database.cachedSmsCandidates()
    private val api = retrofit.create(SmsCandidateApi::class.java)
    private val json = Json { encodeDefaults = true }
    private val installSeed: String by lazy {
        val preferences = context.getSharedPreferences("sms_ingestion", Context.MODE_PRIVATE)
        preferences.getString("install_seed", null) ?: UUID.randomUUID().toString().also {
            check(preferences.edit().putString("install_seed", it).commit())
        }
    }

    /** Read a bounded seven-day window, then drain the owner-private retry queue. */
    override suspend fun synchronize(session: AccountSession): SmsSyncResult {
        val end = Instant.now()
        val start = end.minus(7, ChronoUnit.DAYS)
        var page = scan(session, start, end)
        while (page is SmsImportResult.Page && page.next != null) {
            page = scan(session, start, end, page.next)
        }
        var total = 0
        do {
            val submitted = submitPending(session)
            total += submitted
        } while (submitted > 0)
        return SmsSyncResult(page != SmsImportResult.Unavailable, total)
    }

    /** Import a bounded on-device page, without making a network request. */
    suspend fun scan(
        session: AccountSession,
        start: Instant,
        end: Instant,
        after: InboxPosition? = null,
    ): SmsImportResult = withContext(Dispatchers.IO) {
        stageSmsPage(inbox.read(start, end, after), parser) { position, facts ->
            insert(session.owner, position, facts)
        }
    }

    /** Submit one bounded set of unsent observations; failed or lost responses can be replayed. */
    suspend fun submitPending(session: AccountSession): Int = withContext(Dispatchers.IO) {
        var submitted = 0
        for (id in dao.pending(session.owner, limit = 50)) {
            val row = dao.find(session.owner, id) ?: continue
            if (row.candidateId != null) continue
            val delivery = json.decodeFromString<SmsCandidateDelivery>(
                cipher.decrypt(session.owner, row.id, row.ciphertext),
            )
            val receipt = try {
                api.stage("Bearer " + session.accessToken, delivery)
            } catch (error: HttpException) {
                if (error.code() == 401 || error.code() == 403) throw SessionExpired()
                throw error
            }
            dao.markSubmitted(session.owner, id, receipt.id)
            submitted++
        }
        submitted
    }

    private suspend fun insert(owner: String, position: InboxPosition, facts: SmsFacts): Boolean {
        val id = canonicalSmsFingerprint(installSeed, owner, facts, position.receivedMillis)
        val delivery = SmsCandidateDelivery(
            source = "SMS",
            namespace = "android-sms:" + digest(installSeed + ":" + owner),
            messageId = UUID.randomUUID().toString(),
            confidence = facts.confidence,
            facts = WireFacts(
                amount = facts.amount, currency = facts.currency, direction = facts.direction,
                kind = facts.kind, timestamp = facts.timestamp?.toString(), merchant = facts.merchant,
                accountReference = facts.accountReference, externalReference = facts.externalReference,
            ),
        )
        val ciphertext = cipher.encrypt(owner, id, json.encodeToString(delivery).encodeToByteArray())
        return dao.insertIfAbsent(CachedSmsCandidate(owner, id, ciphertext)) != -1L
    }

    /**
     * Parses a single incoming SMS strictly on-device, discards OTP/non-financial content,
     * and stages encrypted normalized facts only. Raw SMS text and sender never persist.
     */
    suspend fun ingestIncoming(
        session: AccountSession,
        sender: String?,
        body: String,
        receivedMillis: Long,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!isLikelyTransactionalSender(sender)) return@withContext false
        val parsed = parser.parse(body)
        if (parsed !is SmsParseResult.Parsed) return@withContext false
        insert(session.owner, InboxPosition(receivedMillis, rowId = -1L), parsed.facts)
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface SmsIngestionModule {
    @Binds fun bindSmsCandidateSync(implementation: SmsCandidateIngestion): SmsCandidateSync
}
