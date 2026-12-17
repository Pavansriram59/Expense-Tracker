package com.financetracker.data.transactions

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.financetracker.domain.accounts.AccountRepository
import com.financetracker.domain.accounts.AccountSessions
import com.financetracker.domain.accounts.SessionExpired
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.Retrofit

/** Schedules immediate delivery and a persistent recovery pass for a commit-before-enqueue crash. */
@Singleton
internal class TransactionSyncScheduler @Inject constructor(@ApplicationContext private val context: Context) {
    fun schedule() {
        val work = WorkManager.getInstance(context)
        val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        work.enqueueUniquePeriodicWork(
            "transaction-outbox-recovery", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<TransactionSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(online).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build(),
        )
        work.enqueueUniqueWork(
            "transaction-outbox", ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<TransactionSyncWorker>()
                .setConstraints(online).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build(),
        )
    }
}

/** Serializes foreground-triggered and periodic delivery against the same owner queue. */
@Singleton
internal class TransactionSyncRunner @Inject constructor(
    retrofit: Retrofit,
    private val sessions: AccountSessions,
    private val queue: RoomTransactionOutbox,
    private val accounts: AccountRepository,
) {
    private val api = retrofit.create(LedgerApi::class.java)
    private val delivery = Mutex()

    suspend fun run(): DeliveryResult = delivery.withLock {
        sessions.restore()
        val active = sessions.active.value ?: return@withLock DeliveryResult.PAUSED
        val bearer = "Bearer ${active.accessToken}"
        var submitted = false
        val result = deliverTransactions(active.owner, queue, { sessions.active.value === active }) { row, payload ->
            val draft = payload.draft
            val posting = when {
                payload.version != 0 -> api.edit(
                    bearer, checkNotNull(row.serverId), row.mutationId, WireRevision(payload.version, draft),
                )
                draft.kind == "TRANSFER" -> api.transfer(bearer, row.mutationId, draft)
                else -> api.create(bearer, row.mutationId, draft)
            }
            submitted = true
            posting
        }
        if (result == DeliveryResult.AUTH_REQUIRED) sessions.clear(active)
        if (submitted && sessions.active.value === active) {
            try {
                accounts.refresh(active)
            } catch (_: SessionExpired) {
                sessions.clear(active)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A failed read must not change the result of an acknowledged financial write.
            }
        }
        result
    }
}

internal class TransactionSyncWorker(
    context: Context, parameters: WorkerParameters, private val runner: TransactionSyncRunner,
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = try {
        if (runner.run() == DeliveryResult.RETRY) Result.retry() else Result.success()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Preserve durable queue contents on local storage or initialization failure.
        Result.retry()
    }
}

/** Creates the worker with Hilt-owned dependencies, without adding another annotation processor. */
internal class TransactionSyncWorkerFactory @Inject constructor(
    private val runner: Provider<TransactionSyncRunner>,
) : WorkerFactory() {
    override fun createWorker(
        appContext: Context, workerClassName: String, workerParameters: WorkerParameters,
    ): ListenableWorker? = if (workerClassName == TransactionSyncWorker::class.java.name) {
        TransactionSyncWorker(appContext, workerParameters, runner.get())
    } else null
}
