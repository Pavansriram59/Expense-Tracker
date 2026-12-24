package com.financetracker.domain.ingestion

import com.financetracker.domain.accounts.AccountSession

/** Result of an explicitly requested import of recent, permitted on-device alerts. */
internal data class SmsSyncResult(val inboxAvailable: Boolean, val submitted: Int)

/** Synchronizes minimized observations without exposing inbox messages to presentation. */
internal fun interface SmsCandidateSync {
    suspend fun synchronize(session: AccountSession): SmsSyncResult
}
