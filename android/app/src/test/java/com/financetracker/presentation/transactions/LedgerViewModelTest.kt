package com.financetracker.presentation.transactions

import androidx.lifecycle.viewModelScope
import com.financetracker.domain.accounts.Account
import com.financetracker.domain.accounts.AccountDraft
import com.financetracker.domain.accounts.AccountRepository
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.ingestion.SmsCandidateSync
import com.financetracker.domain.ingestion.SmsSyncResult
import com.financetracker.domain.transactions.Candidate
import com.financetracker.domain.transactions.CandidateDecision
import com.financetracker.domain.transactions.CandidateMatch
import com.financetracker.domain.transactions.LedgerFilter
import com.financetracker.domain.transactions.LedgerKind
import com.financetracker.domain.transactions.LedgerPage
import com.financetracker.domain.transactions.LedgerRepository
import com.financetracker.domain.transactions.LocalTransactionChange
import com.financetracker.domain.transactions.Posting
import com.financetracker.domain.transactions.PostingDraft
import java.io.IOException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LedgerViewModelTest {
    @Test
    fun localSaveDoesNotWaitForAnInterruptedLedgerRefresh() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = RecordingLedger().apply {
            refreshBarrier = CompletableDeferred()
            failFirstSave = false
        }
        val model = LedgerViewModel(repository, ReadAccounts, NoSms)
        try {
            model.bind(AccountSession("owner", "synthetic"))
            advanceUntilIdle()
            assertTrue(model.state.value.refreshing)
            model.create(LedgerKind.INCOME)
            model.save(PostingDraft(LedgerKind.INCOME, "bank", amount = "2.50"))
            advanceUntilIdle()
            assertEquals(1, repository.keys.size)
            assertTrue(model.state.value.panel is LedgerPanel.List)
            assertTrue(model.state.value.refreshing)
            assertTrue(model.state.value.notice.orEmpty().contains("Saved on this device"))
            val cached = model.state.value.postings.single()
            model.details(cached)
            model.edit(cached)
            model.save(PostingDraft(LedgerKind.INCOME, "bank", amount = "3.50"))
            advanceUntilIdle()
            assertEquals(listOf("edit:tx:1"), repository.operations)
            assertEquals(0, repository.detailRequests)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun retainsPostingKeyOnRetryThenEditsAndVoidsTheSelectedRecord() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = RecordingLedger()
        val model = LedgerViewModel(repository, ReadAccounts, NoSms)
        try {
            model.bind(AccountSession("owner", "synthetic"))
            advanceUntilIdle()
            model.create(LedgerKind.INCOME)
            val draft = PostingDraft(LedgerKind.INCOME, "bank", amount = "12.34")
            model.save(draft)
            advanceUntilIdle()
            assertTrue(model.state.value.panel is LedgerPanel.Editor)
            model.save(draft)
            advanceUntilIdle()
            assertEquals(1, repository.keys.distinct().size)
            val row = model.state.value.postings.single()
            model.edit(row)
            model.save(draft.copy(amount = "13.34"))
            advanceUntilIdle()
            model.void(row)
            advanceUntilIdle()
            assertEquals(listOf("edit:tx:1", "void:tx"), repository.operations)
            model.bind(null)
            assertFalse(model.state.value.signedIn)
            assertTrue(model.state.value.postings.isEmpty())
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun pendingReviewUsesTheObservedVersionForConfirmAndReject() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = RecordingLedger()
        val model = LedgerViewModel(repository, ReadAccounts, NoSms)
        try {
            model.bind(AccountSession("owner", "synthetic"))
            model.showQueue(true)
            advanceUntilIdle()
            val candidate = model.state.value.candidates.single()
            model.openCandidate(candidate)
            model.save(candidate.draft, confirm = true, shared = true)
            advanceUntilIdle()
            assertEquals("posted-fixture", model.state.value.splitTarget)
            model.consumeSplitTarget()
            model.importSms()
            advanceUntilIdle()
            assertTrue(model.state.value.notice.orEmpty().contains("unavailable"))
            model.openCandidate(candidate)
            model.findMatches(candidate)
            advanceUntilIdle()
            val match = model.state.value.candidateMatches.orEmpty().single()
            model.link(candidate, match)
            advanceUntilIdle()
            model.reject(candidate.copy(id = "other", version = 5))
            advanceUntilIdle()
            assertEquals(listOf("CONFIRM:pending:3", "LINK_CANDIDATE:pending:3", "REJECT:other:5"), repository.operations)
            assertEquals("gmail-fixture", repository.decisions[1].otherCandidateId)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun openingCandidateWithBlankDatePopulatesValidUtcTimestamp() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = RecordingLedger()
        val model = LedgerViewModel(repository, ReadAccounts, NoSms)
        try {
            model.bind(AccountSession("owner", "synthetic"))
            model.showQueue(true)
            advanceUntilIdle()
            val blankDate = Candidate(
                "legacy-cache", 1, "GMAIL", "PENDING",
                PostingDraft(LedgerKind.EXPENSE, amount = "272.00", currency = "INR", date = ""),
                hasObservedTimestamp = false,
            )
            model.openCandidate(blankDate)
            val editor = model.state.value.panel as LedgerPanel.Editor
            assertTrue(editor.draft.date.endsWith("Z"))
            assertTrue(runCatching { java.time.Instant.parse(editor.draft.date) }.isSuccess)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun quickConfirmPostsValidDraftAndOpensEditorWhenFieldsAreMissing() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = RecordingLedger()
        val model = LedgerViewModel(repository, ReadAccounts, NoSms)
        try {
            model.bind(AccountSession("owner", "synthetic"))
            model.showQueue(true)
            advanceUntilIdle()

            // Incomplete candidate (missing accountId) must open the review editor instead of posting.
            val missingAccount = Candidate(
                "missing-acc", 2, "GMAIL", "PENDING",
                PostingDraft(LedgerKind.EXPENSE, accountId = "", amount = "500.00", currency = "INR"),
            )
            model.quickConfirm(missingAccount)
            advanceUntilIdle()
            assertTrue(model.state.value.panel is LedgerPanel.Editor)
            assertTrue(model.state.value.error.orEmpty().contains("Select an account"))
            assertTrue(repository.operations.isEmpty())

            // Complete candidate confirms directly without opening the editor.
            model.closePanel()
            val validCandidate = model.state.value.candidates.single()
            model.quickConfirm(validCandidate)
            advanceUntilIdle()
            assertTrue(model.state.value.panel is LedgerPanel.List)
            assertEquals(listOf("CONFIRM:pending:3"), repository.operations)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun clearsNoticeUpdatesCategoryInPlaceAndAutoCategorizesImports() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = RecordingLedger().apply { failFirstSave = false }
        val model = LedgerViewModel(repository, ReadAccounts, NoSms)
        try {
            model.bind(AccountSession("owner", "synthetic"))
            advanceUntilIdle()
            val posting = model.state.value.postings.single()

            // Updating category from Details keeps Details open with updated category and shows notice.
            model.details(posting)
            model.updateCategory(posting, "Refund")
            advanceUntilIdle()
            val updatedDetails = model.state.value.panel as LedgerPanel.Details
            assertEquals("Refund", updatedDetails.posting.category)
            assertEquals("Category updated.", model.state.value.notice)
            assertEquals("edit:tx:1", repository.operations.single())

            // Voided or transfer postings ignore category updates.
            model.updateCategory(posting.copy(voided = true), "Salary")
            model.updateCategory(posting.copy(kind = LedgerKind.TRANSFER), "Salary")
            advanceUntilIdle()
            assertEquals(1, repository.operations.size)

            // clearNotice clears only the transient notice.
            model.clearNotice()
            assertEquals(null, model.state.value.notice)

            // Opening an imported candidate auto-categorizes recognized payees only.
            val swiggyCandidate = Candidate(
                "imp-1", 1, "GMAIL", "PENDING",
                PostingDraft(LedgerKind.EXPENSE, "bank", amount = "250.00", currency = "INR", description = "Swiggy Order"),
            )
            model.openCandidate(swiggyCandidate)
            assertEquals("Food & dining", (model.state.value.panel as LedgerPanel.Editor).draft.category)

            val unknownCandidate = Candidate(
                "imp-2", 1, "GMAIL", "PENDING",
                PostingDraft(LedgerKind.EXPENSE, "bank", amount = "272.00", currency = "INR", description = "HDFC Bank"),
            )
            model.openCandidate(unknownCandidate)
            assertEquals("", (model.state.value.panel as LedgerPanel.Editor).draft.category)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    private class RecordingLedger : LedgerRepository {
        val keys = mutableListOf<String>()
        val operations = mutableListOf<String>()
        val decisions = mutableListOf<CandidateDecision>()
        var refreshBarrier: CompletableDeferred<Unit>? = null
        var failFirstSave = true
        var detailRequests = 0
        private val posting = Posting("tx", "bank", null, LedgerKind.INCOME, 1234, 1234,
            "INR", "2026-12-12T12:00:00Z", null, null, null, null, 1, false, listOf("MANUAL"))
        private val postings = MutableStateFlow(LedgerPage(listOf(posting), false))
        private val candidate = Candidate("pending", 3, "SMS", "PENDING",
            PostingDraft(LedgerKind.EXPENSE, "bank", amount = "12.34"))

        override fun observePostings(owner: String, filter: LedgerFilter, page: Int) =
            postings.also { check(owner == "owner") }

        override fun observeCandidates(owner: String, status: String, page: Int) =
            flowOf(LedgerPage(listOf(candidate), false))

        override suspend fun refreshPostings(session: AccountSession, filter: LedgerFilter, page: Int) {
            refreshBarrier?.await()
        }
        override suspend fun refreshCandidates(session: AccountSession, status: String, page: Int) = Unit
        override suspend fun detail(session: AccountSession, id: String): Posting {
            detailRequests++
            return posting
        }
        override suspend fun create(session: AccountSession, draft: PostingDraft, key: String) {
            keys += key
            if (failFirstSave && keys.size == 1) throw IOException("Synthetic local write failure")
        }

        override fun observeLocalChanges(owner: String) = flowOf(emptyList<LocalTransactionChange>())

        override suspend fun edit(session: AccountSession, posting: Posting, draft: PostingDraft) {
            operations += "edit:${posting.id}:${posting.version}"
        }

        override suspend fun retry(session: AccountSession, change: LocalTransactionChange) = Unit
        override suspend fun discard(session: AccountSession, change: LocalTransactionChange) = Unit
        override suspend fun replace(
            session: AccountSession, change: LocalTransactionChange, draft: PostingDraft, version: Int?,
        ) = Unit

        override suspend fun void(session: AccountSession, id: String) {
            operations += "void:$id"
        }

        override suspend fun deleteAll(session: AccountSession) {
            operations += "deleteAll"
        }

        override suspend fun review(session: AccountSession, id: String, version: Int, draft: PostingDraft) = Unit

        override suspend fun matches(session: AccountSession, id: String) =
            listOf(CandidateMatch("gmail-fixture", null, "GMAIL", null, null, listOf("ACCOUNT_MATCH")))

        override suspend fun decide(session: AccountSession, id: String, decision: CandidateDecision): String {
            decisions += decision
            operations += decision.action.name + ":" + id + ":" + decision.version
            return "posted-fixture"
        }
    }

    private val NoSms = SmsCandidateSync { SmsSyncResult(inboxAvailable = false, submitted = 0) }

    private object ReadAccounts : AccountRepository {
        override suspend fun register(name: String, email: String, password: String) = error("Not used")
        override fun accounts(owner: String) = flowOf(emptyList<Account>())
        override suspend fun refresh(session: AccountSession) = Unit
        override suspend fun signIn(email: String, password: String): AccountSession = error("not used")
        override suspend fun signOut(session: AccountSession): Unit = error("not used")
        override suspend fun detail(session: AccountSession, id: String): Account = error("not used")
        override suspend fun create(session: AccountSession, draft: AccountDraft): Unit = error("not used")
        override suspend fun update(session: AccountSession, id: String, draft: AccountDraft): Unit = error("not used")
        override suspend fun archive(session: AccountSession, id: String): Unit = error("not used")
    }
}
