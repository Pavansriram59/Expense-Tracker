package com.financetracker.data.ingestion

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.financetracker.data.transactions.ledgerCode
import com.financetracker.domain.accounts.AccountRepository
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.accounts.AccountSessions
import com.financetracker.domain.accounts.SessionExpired
import com.financetracker.domain.ingestion.SmsCandidateSync
import com.financetracker.domain.ingestion.SmsSyncResult
import com.financetracker.domain.transactions.IstZone
import com.financetracker.domain.transactions.LedgerFilter
import com.financetracker.domain.transactions.LedgerRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException

/** Terminal or retry signal returned by [executeDailyIngestionSync]. */
internal sealed interface DailySyncOutcome {
    data object Complete : DailySyncOutcome
    data object Retry : DailySyncOutcome
}

/**
 * Computes milliseconds from [now] until the next `00:00` in [zone] (defaults to IST).
 * Android Doze and battery optimizations may shift actual WorkManager execution past midnight.
 */
internal fun millisUntilNextMidnightIst(now: Instant, zone: ZoneId = IstZone): Long {
    val nextMidnight = now.atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant()
    return Duration.between(now, nextMidnight).toMillis().coerceAtLeast(1L)
}

/**
 * Runs incremental Gmail import and permitted on-device SMS sync independently so a failure in
 * one source does not block the other. Never logs PII or raw message content.
 */
internal suspend fun executeDailyIngestionSync(
    restoreSession: suspend () -> AccountSession?,
    clearSession: suspend (AccountSession) -> Unit,
    syncGmail: suspend (AccountSession) -> Pair<GmailStatus, GmailBatch?>,
    syncSms: suspend (AccountSession) -> SmsSyncResult,
    refreshCaches: suspend (AccountSession) -> Unit = {},
): DailySyncOutcome {
    val active = restoreSession() ?: return DailySyncOutcome.Complete
    var shouldRetry = false
    var shouldRefresh = false

    try {
        val (status, batch) = syncGmail(active)
        if (batch != null) {
            if (batch.status == "retry_wait") shouldRetry = true
            if (batch.staged > 0 || batch.status.startsWith("completed")) shouldRefresh = true
        } else if (status.status != "connected") {
            // Mailbox is disconnected or requires reauthorization; do not retry daily run.
        }
    } catch (_: SessionExpired) {
        clearSession(active)
        return DailySyncOutcome.Complete
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: HttpException) {
        val disabled = error.code() == 503 && error.ledgerCode() in setOf("GMAIL_IMPORT_DISABLED", "GMAIL_DISABLED")
        if (!disabled && (error.code() >= 500 || error.code() == 429)) {
            shouldRetry = true
        }
    } catch (_: Exception) {
        shouldRetry = true
    }

    try {
        val smsResult = syncSms(active)
        if (smsResult.submitted > 0) shouldRefresh = true
    } catch (_: SessionExpired) {
        clearSession(active)
        return DailySyncOutcome.Complete
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: HttpException) {
        if (error.code() >= 500 || error.code() == 429) {
            shouldRetry = true
        }
    } catch (_: Exception) {
        shouldRetry = true
    }

    if (shouldRefresh) {
        try {
            refreshCaches(active)
        } catch (_: SessionExpired) {
            clearSession(active)
            return DailySyncOutcome.Complete
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Server/Room writes already succeeded; foreground refresh can reload caches.
        }
    }

    return if (shouldRetry) DailySyncOutcome.Retry else DailySyncOutcome.Complete
}

/**
 * Schedules a once-per-day periodic sync targeting the next `00:00` IST.
 * Note: Android Doze and battery optimization may defer exact wall-clock execution.
 */
@Singleton
internal class DailyIngestionSyncScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun schedule(now: Instant = Instant.now()) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<DailyIngestionSyncWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(millisUntilNextMidnightIst(now), TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WorkName,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    internal companion object {
        const val WorkName = "daily-ingestion-sync"
    }
}

/** Serializes daily automated Gmail and permitted SMS ingestion across app/worker invocations. */
@Singleton
internal class DailyIngestionSyncRunner @Inject constructor(
    private val sessions: AccountSessions,
    private val gmail: GmailSyncRepository,
    private val sms: SmsCandidateSync,
    private val smsPreferences: SmsIngestionPreferences,
    private val accounts: AccountRepository,
    private val ledger: LedgerRepository,
) {
    private val mutex = Mutex()

    suspend fun run(): DailySyncOutcome = mutex.withLock {
        executeDailyIngestionSync(
            restoreSession = {
                sessions.restore()
                sessions.active.value
            },
            clearSession = { sessions.clear(it) },
            syncGmail = { session ->
                val status = gmail.status(session)
                if (status.status != "connected") {
                    status to null
                } else {
                    status to advanceIncrementalGmail(session)
                }
            },
            syncSms = { session ->
                if (smsPreferences.isAutoScanEnabled()) {
                    sms.synchronize(session).also { result ->
                        if (result.inboxAvailable) smsPreferences.recordScanResult(result.submitted)
                    }
                } else {
                    SmsSyncResult(inboxAvailable = false, submitted = 0)
                }
            },
            refreshCaches = { session ->
                accounts.refresh(session)
                ledger.refreshCandidates(session, "PENDING", 1)
                ledger.refreshPostings(session, LedgerFilter(), 1)
            },
        )
    }

    private suspend fun advanceIncrementalGmail(session: AccountSession): GmailBatch {
        var request = GmailSyncRequest(UUID.randomUUID().toString(), mode = "incremental")
        while (true) {
            val result = gmail.sync(session, request)
            if (result.status != "running") return result
            request = GmailSyncRequest(result.id)
            delay(3_200)
        }
    }
}

/** Periodic WorkManager worker that runs incremental Gmail and permitted on-device SMS sync. */
internal class DailyIngestionSyncWorker(
    context: Context,
    parameters: WorkerParameters,
    private val runner: DailyIngestionSyncRunner,
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = try {
        if (runner.run() == DailySyncOutcome.Retry) Result.retry() else Result.success()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        Result.retry()
    }
}

/** Creates [DailyIngestionSyncWorker] with Hilt-managed dependencies without extra processors. */
internal class DailyIngestionSyncWorkerFactory @Inject constructor(
    private val runner: Provider<DailyIngestionSyncRunner>,
) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? = if (workerClassName == DailyIngestionSyncWorker::class.java.name) {
        DailyIngestionSyncWorker(appContext, workerParameters, runner.get())
    } else null
}
