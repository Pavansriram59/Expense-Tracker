package com.financetracker.presentation.transactions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financetracker.domain.accounts.Account
import com.financetracker.domain.accounts.AccountRepository
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.accounts.formatMinorUnits
import com.financetracker.domain.accounts.SessionExpired
import com.financetracker.domain.ingestion.SmsCandidateSync
import com.financetracker.domain.transactions.Candidate
import com.financetracker.domain.transactions.CandidateDecision
import com.financetracker.domain.transactions.CandidateMatch
import com.financetracker.domain.transactions.LedgerFailure
import com.financetracker.domain.transactions.LedgerFilter
import com.financetracker.domain.transactions.LedgerKind
import com.financetracker.domain.transactions.LedgerRepository
import com.financetracker.domain.transactions.LocalTransactionChange
import com.financetracker.domain.transactions.Posting
import com.financetracker.domain.transactions.PostingDraft
import com.financetracker.domain.transactions.ReviewAction
import com.financetracker.domain.transactions.TransactionCategorizer
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal sealed interface LedgerPanel {
    data object List : LedgerPanel
    data class Details(val posting: Posting) : LedgerPanel
    data class Editor(
        val draft: PostingDraft,
        val posting: Posting? = null,
        val candidate: Candidate? = null,
        val requestKey: String = UUID.randomUUID().toString(),
        val replacement: LocalTransactionChange? = null,
        val reviewedServer: Posting? = null,
    ) : LedgerPanel
}

internal data class LedgerState(
    val signedIn: Boolean = false,
    val owner: String? = null,
    val pending: Boolean = false,
    val status: String = "PENDING",
    val page: Int = 1,
    val filter: LedgerFilter = LedgerFilter(),
    val panel: LedgerPanel = LedgerPanel.List,
    val accounts: List<Account> = emptyList(),
    val postings: List<Posting> = emptyList(),
    val localChanges: List<LocalTransactionChange> = emptyList(),
    val candidates: List<Candidate> = emptyList(),
    val hasMore: Boolean = false,
    val busy: Boolean = false,
    val refreshing: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val candidateMatches: List<CandidateMatch>? = null,
    val splitTarget: String? = null,
    val smsScanning: Boolean = false,
    val smsLastSummary: String? = null,
)

@HiltViewModel
internal class LedgerViewModel @Inject constructor(
    private val ledger: LedgerRepository,
    private val accounts: AccountRepository,
    private val sms: SmsCandidateSync,
) : ViewModel() {
    private val mutable = MutableStateFlow(LedgerState())
    val state = mutable.asStateFlow()
    private var session: AccountSession? = null
    private var observing: Job? = null
    private var accountObserver: Job? = null
    private var outboxObserver: Job? = null
    private var operation: Job? = null
    private var refresh: Job? = null
    private var refreshGeneration = 0
    private var expireSession: (AccountSession) -> Unit = {}

    fun bind(active: AccountSession?, onExpired: (AccountSession) -> Unit = {}) {
        expireSession = onExpired
        if (session === active) return
        observing?.cancel()
        accountObserver?.cancel()
        outboxObserver?.cancel()
        operation?.cancel()
        refresh?.cancel()
        session = active
        mutable.value = LedgerState(signedIn = active != null, owner = active?.owner, pending = state.value.pending)
        if (active != null) {
            accountObserver = viewModelScope.launch {
                accounts.accounts(active.owner)
                    .catch { mutable.update { it.copy(error = "Could not read cached accounts.") } }
                    .collect { rows -> mutable.update { it.copy(accounts = rows) } }
            }
            outboxObserver = viewModelScope.launch {
                ledger.observeLocalChanges(active.owner).catch { cacheError() }.collect { changes ->
                    mutable.update { it.copy(localChanges = changes) }
                }
            }
            reload()
        }
    }

    /** Observe the first pending page without changing the ledger route's filters or page. */
    fun observePendingPreview(owner: String) = ledger.observeCandidates(owner, "PENDING", 1).catch { emit(null) }

    /** Observe the first default ledger page for the Dashboard preview without changing tab filters. */
    fun observeRecentPreview(owner: String) = ledger.observePostings(owner, LedgerFilter(), 1).catch { emit(null) }

    /** Observe filtered postings for Insights category drill-down without mutating the Transactions tab filter. */
    fun observeCategoryPostings(owner: String, filter: LedgerFilter, page: Int = 1) =
        ledger.observePostings(owner, filter, page).catch { emit(null) }

    /** Refresh filtered postings for Insights category drill-down without mutating the Transactions tab filter. */
    suspend fun refreshCategoryPostings(active: AccountSession, filter: LedgerFilter, page: Int = 1) {
        ledger.refreshPostings(active, filter, page)
    }

    /** Refresh the pending preview independently from the active ledger screen. */
    suspend fun refreshPendingPreview(active: AccountSession): Boolean {
        return try {
            ledger.refreshCandidates(active, "PENDING", 1)
            true
        } catch (error: CancellationException) {
            throw error
        } catch (_: SessionExpired) {
            if (session === active) expireSession(active)
            false
        } catch (_: Exception) {
            false
        }
    }

    fun showQueue(pending: Boolean) {
        if (state.value.pending != pending) {
            mutable.update {
                it.copy(pending = pending, page = 1, panel = LedgerPanel.List, loaded = false, hasMore = false)
            }
            val running = operation
            if (state.value.busy) {
                viewModelScope.launch {
                    running?.join()
                    if (state.value.pending == pending) reload()
                }
            } else reload()
        }
    }

    fun applyFilter(filter: LedgerFilter) {
        val error = filter.validate()
        if (error != null) {
            mutable.update { it.copy(error = error) }
            return
        }
        mutable.update { it.copy(filter = filter, page = 1) }
        reload()
    }

    fun selectStatus(status: String) {
        mutable.update { it.copy(status = status, page = 1) }
        reload()
    }

    fun page(delta: Int) {
        mutable.update { it.copy(page = (it.page + delta).coerceAtLeast(1)) }
        reload()
    }

    fun reload() {
        val active = session ?: return
        val request = state.value
        refresh?.cancel()
        val generation = ++refreshGeneration
        observePage(active, request)
        mutable.update { it.copy(refreshing = true) }
        refresh = viewModelScope.launch {
            try {
                refreshPage(active, request)
            } catch (_: SessionExpired) {
                expireSession(active)
                bind(null, expireSession)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutable.update {
                    if (it.panel == LedgerPanel.List && !it.busy) it.copy(error = "Could not refresh. Showing saved records.")
                    else it
                }
            } finally {
                if (session === active && refreshGeneration == generation) {
                    mutable.update { it.copy(refreshing = false) }
                }
            }
        }
    }

    fun create(kind: LedgerKind) {
        mutable.update {
            it.copy(panel = LedgerPanel.Editor(PostingDraft(kind)), error = null, notice = null)
        }
    }

    fun details(posting: Posting) {
        // The list snapshot already contains every editable field. Opening it must not wait for Retrofit.
        mutable.update { it.copy(panel = LedgerPanel.Details(posting), error = null) }
    }

    fun edit(posting: Posting) = openEditor(posting)

    /** Compare a rejected draft to the exact server revision the user can review in the editor. */
    fun reviewConflict(change: LocalTransactionChange) {
        val id = change.serverId ?: return
        runOperation("Could not read the server transaction. Your saved changes are still on this device.") { active ->
            val server = ledger.detail(active, id)
            if (server.voided) throw LedgerFailure("The server transaction was voided. It cannot be edited.")
            openEditor(change.posting, change, server)
        }
    }

    fun correctFailed(change: LocalTransactionChange) = openEditor(change.posting, change)

    fun retry(change: LocalTransactionChange) = updateLocal("Retry queued.") { ledger.retry(it, change) }

    fun discard(change: LocalTransactionChange) = updateLocal("Unsynchronized changes discarded.") {
        ledger.discard(it, change)
    }

    private fun openEditor(
        posting: Posting, replacement: LocalTransactionChange? = null, server: Posting? = null,
    ) {
        val draft = PostingDraft(
            posting.kind, posting.accountId, posting.destinationId.orEmpty(),
            formatMinorUnits(posting.amountMinor), posting.currency, posting.date,
            posting.category.orEmpty(), posting.description.orEmpty(), posting.notes.orEmpty(),
            posting.method.orEmpty(),
        )
        mutable.update {
            it.copy(panel = LedgerPanel.Editor(draft, posting = posting, replacement = replacement, reviewedServer = server), error = null)
        }
    }

    private fun candidateDraft(candidate: Candidate): PostingDraft {
        val base = if (candidate.draft.date.isBlank()) candidate.draft.copy(date = Instant.now().toString())
        else candidate.draft
        return TransactionCategorizer.applyIfUncategorized(base)
    }

    fun openCandidate(candidate: Candidate) {
        mutable.update {
            it.copy(
                panel = LedgerPanel.Editor(candidateDraft(candidate), candidate = candidate),
                candidateMatches = null,
                error = null,
            )
        }
    }

    /** Open a cached posting directly in the details panel when navigating from search. */
    fun openPostingFromSearch(posting: Posting) {
        mutable.update {
            it.copy(pending = false, panel = LedgerPanel.Details(posting), error = null, notice = null)
        }
    }

    /** Open a cached candidate directly in the review editor when navigating from search. */
    fun openCandidateFromSearch(candidate: Candidate) {
        mutable.update {
            it.copy(
                pending = true,
                panel = LedgerPanel.Editor(candidateDraft(candidate), candidate = candidate),
                candidateMatches = null,
                error = null,
                notice = null,
            )
        }
    }

    /** Submit only normalized SMS observations, retaining unacknowledged ones for retry. */
    fun importSms() {
        mutable.update { it.copy(smsScanning = true) }
        runOperation("SMS import could not finish. Retry to send any remaining observations.") { active ->
            try {
                val result = sms.synchronize(active)
                val submitted = "Submitted " + result.submitted + " SMS observations for review."
                val notice = if (result.inboxAvailable) submitted else
                    "Device SMS access is unavailable. Manual entry remains available. " + submitted
                mutable.update { it.copy(notice = notice, smsLastSummary = notice) }
                refreshPage(active, state.value)
            } finally {
                mutable.update { it.copy(smsScanning = false) }
            }
        }
    }

    /** Surface an inline notice (e.g., permission denied) without starting a network call. */
    fun showSmsNotice(message: String) {
        mutable.update { it.copy(notice = message, smsLastSummary = message) }
    }

    /** Open the current server suggestions without creating or merging a transaction. */
    fun findMatches(candidate: Candidate) {
        runOperation("Could not load matches. Check the connection and try again.") { active ->
            val matches = ledger.matches(active, candidate.id)
            mutable.update { it.copy(candidateMatches = matches) }
        }
    }

    fun closeMatches() { mutable.update { it.copy(candidateMatches = null) } }

    /** Apply an explicit pending or posted link; the backend revalidates the decision. */
    fun link(candidate: Candidate, match: CandidateMatch) = mutate("Observations linked without posting.") { active ->
        val decision = if (match.transactionId != null)
            CandidateDecision(candidate.version, ReviewAction.DUPLICATE, transactionId = match.transactionId)
        else CandidateDecision(candidate.version, ReviewAction.LINK_CANDIDATE, otherCandidateId = match.candidateId)
        ledger.decide(active, candidate.id, decision)
        closeMatches()
    }

    fun consumeSplitTarget() { mutable.update { it.copy(splitTarget = null) } }

    fun clearNotice() {
        if (state.value.notice != null) mutable.update { it.copy(notice = null) }
    }

    /** Updates only the category on a non-transfer, non-voided posting via the existing edit path. */
    fun updateCategory(posting: Posting, category: String) {
        val trimmed = category.trim()
        if (posting.voided || posting.kind == LedgerKind.TRANSFER || trimmed.isEmpty()) return
        val draft = TransactionCategorizer.draftWithCategory(posting, trimmed)
        val validationError = draft.validate()
        if (validationError != null) {
            mutable.update { it.copy(error = validationError) }
            return
        }
        val stayInDetails = state.value.panel is LedgerPanel.Details
        runOperation("Could not save the change on this device.") { active ->
            ledger.edit(active, posting, draft)
            val nextPanel = if (stayInDetails) {
                LedgerPanel.Details(posting.copy(category = trimmed))
            } else {
                LedgerPanel.List
            }
            mutable.update { it.copy(panel = nextPanel, notice = "Category updated.") }
        }
    }

    fun closePanel() {
        if (!state.value.busy) mutable.update { it.copy(panel = LedgerPanel.List, error = null) }
    }

    fun save(draft: PostingDraft, confirm: Boolean = false, shared: Boolean = false, separate: Boolean = false, occurrence: String? = null) {
        val editor = state.value.panel as? LedgerPanel.Editor ?: return
        val error = draft.validate()
        if (error != null) {
            mutable.update { it.copy(error = error) }
            return
        }
        val candidate = editor.candidate
        if (candidate == null) {
            updateLocal("Saved on this device. It will sync when connected.") { active ->
                when {
                    editor.replacement != null -> ledger.replace(active, editor.replacement, draft, editor.reviewedServer?.version)
                    editor.posting != null -> ledger.edit(active, editor.posting, draft)
                    else -> ledger.create(active, draft, editor.requestKey)
                }
            }
            return
        }
        mutate(if (confirm) "Transaction saved." else "Review saved.") { active ->
            if (confirm) {
                val posted = ledger.decide(active, candidate.id,
                    CandidateDecision(candidate.version, ReviewAction.CONFIRM, draft, allowSeparate = separate, occurrenceId = occurrence))
                mutable.update { it.copy(candidateMatches = null, splitTarget = posted.takeIf { shared }) }
            } else ledger.review(active, candidate.id, candidate.version, draft)
        }
    }

    fun reject(candidate: Candidate) = mutate("Candidate rejected.") {
        ledger.decide(it, candidate.id, CandidateDecision(candidate.version, ReviewAction.REJECT))
    }

    /**
     * Quickly approves a pending candidate when all required ledger fields are valid;
     * otherwise opens the candidate review editor so the user completes missing details first.
     */
    fun quickConfirm(candidate: Candidate) {
        val draft = candidateDraft(candidate)
        val validationError = draft.validate()
        if (validationError != null) {
            mutable.update {
                it.copy(
                    panel = LedgerPanel.Editor(draft, candidate = candidate),
                    candidateMatches = null,
                    error = "Review required before posting: $validationError",
                )
            }
            return
        }
        mutate("Transaction saved.") { active ->
            ledger.decide(active, candidate.id, CandidateDecision(candidate.version, ReviewAction.CONFIRM, draft))
        }
    }

    fun void(posting: Posting) = mutate("Transaction voided.") {
        if (state.value.localChanges.any { it.serverId == posting.id }) {
            throw LedgerFailure("Wait for this transaction's saved changes to synchronize before voiding it.")
        }
        ledger.void(it, posting.id)
    }

    private fun updateLocal(notice: String, work: suspend (AccountSession) -> Unit) {
        runOperation("Could not save the change on this device.") { active ->
            work(active)
            mutable.update { it.copy(panel = LedgerPanel.List, notice = notice) }
        }
    }

    private fun mutate(notice: String, work: suspend (AccountSession) -> Unit) {
        runOperation("Could not confirm the change. Refresh before retrying.") { active ->
            work(active)
            mutable.update { it.copy(panel = LedgerPanel.List, candidateMatches = null, notice = notice) }
            val request = state.value
            try {
                refreshPage(active, request)
                accounts.refresh(active)
            } catch (expired: SessionExpired) {
                throw expired
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(error = "Change saved. Refresh to see current data.") }
            }
        }
    }

    private suspend fun refreshPage(active: AccountSession, request: LedgerState) {
        if (request.pending) ledger.refreshCandidates(active, request.status, request.page)
        else ledger.refreshPostings(active, request.filter, request.page)
        if (observing?.isActive != true) observePage(active, request)
    }

    private fun observePage(active: AccountSession, request: LedgerState) {
        observing?.cancel()
        mutable.update { it.copy(postings = emptyList(), candidates = emptyList(), loaded = false, hasMore = false) }
        observing = viewModelScope.launch {
            if (request.pending) {
                ledger.observeCandidates(active.owner, request.status, request.page).catch { cacheError() }.collect { page ->
                    mutable.update { it.copy(candidates = page?.items.orEmpty(), loaded = page != null, hasMore = page?.hasMore == true) }
                }
            } else {
                ledger.observePostings(active.owner, request.filter, request.page).catch { cacheError() }.collect { page ->
                    mutable.update { it.copy(postings = page?.items.orEmpty(), loaded = page != null, hasMore = page?.hasMore == true) }
                }
            }
        }
    }

    fun deleteAll() = runOperation("Could not delete all transactions.") { active ->
        ledger.deleteAll(active)
        mutable.update {
            it.copy(
                page = 1,
                panel = LedgerPanel.List,
                notice = "All transactions deleted.",
                postings = emptyList(),
                candidates = emptyList(),
            )
        }
        reload()
    }

    private fun cacheError() {
        mutable.update { it.copy(error = "Could not read cached records. Try refreshing.") }
    }

    private fun runOperation(fallback: String, block: suspend (AccountSession) -> Unit) {
        val active = session ?: return
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, error = null, notice = null) }
        operation = viewModelScope.launch {
            try {
                block(active)
            } catch (_: SessionExpired) {
                expireSession(active)
                bind(null, expireSession)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: LedgerFailure) {
                mutable.update { it.copy(error = failure.message ?: fallback) }
                if (state.value.pending && failure.code in setOf("VERSION_CONFLICT", "ALREADY_REVIEWED", "MATCH_CHANGED")) {
                    reload()
                }
            } catch (_: Exception) {
                mutable.update { it.copy(error = fallback) }
            } finally {
                if (session === active) mutable.update { it.copy(busy = false) }
            }
        }
    }
}
