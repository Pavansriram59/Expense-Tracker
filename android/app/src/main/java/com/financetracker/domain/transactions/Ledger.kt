package com.financetracker.domain.transactions

import com.financetracker.domain.accounts.AccountSession
import java.time.Instant
import kotlinx.coroutines.flow.Flow

internal enum class LedgerKind { INCOME, EXPENSE, TRANSFER }

internal data class Posting(
    val id: String,
    val accountId: String,
    val destinationId: String?,
    val kind: LedgerKind,
    val amountMinor: Long,
    val originalMinor: Long,
    val currency: String,
    val date: String,
    val category: String?,
    val description: String?,
    val notes: String?,
    val method: String?,
    val version: Int,
    val voided: Boolean,
    val sources: List<String>,
    val personalAmountMinor: Long? = null,
    val needsCheck: Boolean = false,
)

/** The visible disposition of a local transaction; only synchronized rows are canonical. */
internal enum class TransactionSyncState(val label: String) {
    PENDING("Pending"),
    SYNCHRONIZING("Synchronizing"),
    SYNCHRONIZED("Synchronized"),
    FAILED("Failed"),
    CONFLICT("Conflict"),
}

/** Latest saved draft and the head of its ordered chain, including any reason it is blocked. */
internal data class LocalTransactionChange(
    val posting: Posting,
    val serverId: String?,
    val headKey: String,
    val state: TransactionSyncState,
    val errorCode: String?,
    val queuedCount: Int,
)

internal data class Candidate(
    val id: String,
    val version: Int,
    val source: String,
    val status: String,
    val draft: PostingDraft,
    val sources: List<String> = listOf(source),
    val observationKind: String = "payment",
    val originalAmount: String = draft.amount,
    val originalCurrency: String = draft.currency,
    val hasObservedTimestamp: Boolean = true,
    val accountReference: String? = null,
)

/** One owner-scoped backend suggestion; a pending target is not yet a ledger entry. */
internal data class CandidateMatch(
    val candidateId: String, val transactionId: String?, val source: String,
    val merchant: String?, val timestamp: String?, val reasons: List<String>,
    val occurrenceId: String? = null,
)

internal enum class ReviewAction { CONFIRM, REJECT, DUPLICATE, LINK_CANDIDATE }

/** A versioned review action, kept separate from posting drafts and original facts. */
internal data class CandidateDecision(
    val version: Int,
    val action: ReviewAction,
    val draft: PostingDraft? = null,
    val transactionId: String? = null,
    val otherCandidateId: String? = null,
    val allowSeparate: Boolean = false,
    val occurrenceId: String? = null,
)

internal data class LedgerPage<T>(val items: List<T>, val hasMore: Boolean)

internal class LedgerFailure(message: String, val code: String? = null) : Exception(message)

internal data class LedgerFilter(
    val query: String = "",
    val accountId: String = "",
    val kind: LedgerKind? = null,
    val category: String = "",
    val from: String = "",
    val to: String = "",
    val minimum: String = "",
    val maximum: String = "",
) {
    fun validate(): String? {
        val dates = listOf(from, to).filter(String::isNotBlank)
        if (dates.any { runCatching { Instant.parse(it) }.isFailure }) return "Use valid ISO timestamps for dates."
        if (from.isNotBlank() && to.isNotBlank() && Instant.parse(from) > Instant.parse(to)) {
            return "The start date must not be after the end date."
        }
        val amounts = listOf(minimum, maximum).filter(String::isNotBlank)
        if (amounts.any { !it.matches(DecimalAmount) }) return "Use decimal amounts with up to two decimal places."
        if (minimum.isNotBlank() && maximum.isNotBlank() && minimum.toBigDecimal() > maximum.toBigDecimal()) {
            return "The minimum must not exceed the maximum amount."
        }
        return null
    }
}

private val DecimalAmount = Regex("[0-9]{1,12}(\\.[0-9]{1,2})?")
private val Currency = Regex("[A-Za-z]{3}")

internal data class PostingDraft(
    val kind: LedgerKind,
    val accountId: String = "",
    val destinationId: String = "",
    val amount: String = "",
    val currency: String = "INR",
    val date: String = Instant.now().toString(),
    val category: String = "",
    val description: String = "",
    val notes: String = "",
    val method: String = "",
) {
    fun validate(): String? = when {
        accountId.isBlank() -> "Select an account."
        kind == LedgerKind.TRANSFER && (destinationId.isBlank() || accountId == destinationId) ->
            "Select a different destination account."
        !amount.matches(DecimalAmount) || amount.toBigDecimal().signum() <= 0 ->
            "Enter a positive amount with up to two decimal places."
        !currency.matches(Currency) -> "Enter a three-letter currency."
        runCatching { Instant.parse(date) }.isFailure -> "Enter a valid date such as 2026-12-25."
        category.length > 80 || description.length > 200 || notes.length > 1000 || method.length > 40 ->
            "Shorten the category, description, notes, or payment method."
        else -> null
    }
}

internal interface LedgerRepository {
    fun observePostings(owner: String, filter: LedgerFilter, page: Int): Flow<LedgerPage<Posting>?>
    /** Observe unsynchronized local changes separately from canonical ledger totals. */
    fun observeLocalChanges(owner: String): Flow<List<LocalTransactionChange>>
    fun observeCandidates(owner: String, status: String, page: Int): Flow<LedgerPage<Candidate>?>
    suspend fun refreshPostings(session: AccountSession, filter: LedgerFilter, page: Int)
    suspend fun refreshCandidates(session: AccountSession, status: String, page: Int)
    suspend fun detail(session: AccountSession, id: String): Posting
    suspend fun create(session: AccountSession, draft: PostingDraft, key: String)
    suspend fun edit(session: AccountSession, posting: Posting, draft: PostingDraft)
    /** Retry a rejected request unchanged and never regenerate a key for an ambiguous delivery. */
    suspend fun retry(session: AccountSession, change: LocalTransactionChange)
    /** Resolve a blocked chain with a reviewed draft and an optional observed server version. */
    suspend fun replace(session: AccountSession, change: LocalTransactionChange, draft: PostingDraft, version: Int?)
    /** Explicitly discard a rejected chain only; an in-flight write cannot be discarded. */
    suspend fun discard(session: AccountSession, change: LocalTransactionChange)
    suspend fun void(session: AccountSession, id: String)
    /** Permanently delete all owner transactions, candidates, and linked splits for testing. */
    suspend fun deleteAll(session: AccountSession)
    suspend fun review(session: AccountSession, id: String, version: Int, draft: PostingDraft)
    suspend fun matches(session: AccountSession, id: String): List<CandidateMatch>
    suspend fun decide(session: AccountSession, id: String, decision: CandidateDecision): String?
}
