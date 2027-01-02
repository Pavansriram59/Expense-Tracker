package com.financetracker

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.DelegatingWorkerFactory
import com.financetracker.data.ingestion.DailyIngestionSyncScheduler
import com.financetracker.data.ingestion.DailyIngestionSyncWorkerFactory
import com.financetracker.data.transactions.TransactionSyncWorkerFactory
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/** Provides app-wide injection and on-demand WorkManager initialization. */
@HiltAndroidApp
class FinanceTrackerApplication : Application(), Configuration.Provider {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory
    @Inject
    internal lateinit var transactionSyncWorkerFactory: TransactionSyncWorkerFactory
    @Inject
    internal lateinit var dailyIngestionSyncWorkerFactory: DailyIngestionSyncWorkerFactory
    @Inject
    internal lateinit var dailyIngestionSyncScheduler: DailyIngestionSyncScheduler

    override fun onCreate() {
        super.onCreate()
        dailyIngestionSyncScheduler.schedule()
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(DelegatingWorkerFactory().apply {
            addFactory(transactionSyncWorkerFactory)
            addFactory(dailyIngestionSyncWorkerFactory)
            addFactory(workerFactory)
        }).build()
}
