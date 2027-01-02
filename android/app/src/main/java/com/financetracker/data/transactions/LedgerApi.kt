package com.financetracker.data.transactions

import com.financetracker.domain.accounts.formatMinorUnits
import com.financetracker.domain.accounts.toMinorUnits
import com.financetracker.domain.transactions.Candidate
import com.financetracker.domain.transactions.CandidateMatch
import com.financetracker.domain.transactions.LedgerFilter
import com.financetracker.domain.transactions.LedgerKind
import com.financetracker.domain.transactions.Posting
import com.financetracker.domain.transactions.PostingDraft
import com.financetracker.domain.transactions.normalizeUtcTimestamp
import java.time.Instant
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.Path
import retrofit2.http.POST
import retrofit2.http.Query
import retrofit2.http.QueryMap

@Serializable
internal data class WireDraft(
    @SerialName("transaction_type") val kind: String,
    @SerialName("account_id") val accountId: String,
    @SerialName("to_account_id") val destinationId: String? = null,
    val amount: String,
    val currency: String,
    @SerialName("transaction_date") val date: String,
    val category: String? = null,
    val description: String? = null,
    val notes: String? = null,
    @SerialName("payment_method") val method: String? = null,
) {
    fun toDomain() = PostingDraft(
        LedgerKind.valueOf(kind), accountId, destinationId.orEmpty(), amount, currency, date,
        category.orEmpty(), description.orEmpty(), notes.orEmpty(), method.orEmpty(),
    )
}

internal fun PostingDraft.toWire() = WireDraft(
    kind.name, accountId, destinationId.takeIf { kind == LedgerKind.TRANSFER && it.isNotEmpty() },
    amount, currency.uppercase(Locale.ROOT), Instant.parse(date).toString(),
    category.trim().takeIf { kind != LedgerKind.TRANSFER && it.isNotEmpty() },
    description.trim().ifEmpty { null }, notes.trim().ifEmpty { null }, method.trim().ifEmpty { null },
)

@Serializable
internal data class WireSource(val source: String)

@Serializable
internal data class WirePosting(
    val id: String,
    @SerialName("user_id") val owner: String,
    @SerialName("account_id") val accountId: String,
    @SerialName("to_account_id") val destinationId: String? = null,
    @SerialName("transaction_type") val kind: String,
    val amount: String,
    @SerialName("original_amount") val original: String,
    val currency: String,
    @SerialName("transaction_date") val date: String,
    val category: String? = null,
    val description: String? = null,
    val notes: String? = null,
    @SerialName("payment_method") val method: String? = null,
    val version: Int,
    val status: String,
    val sources: List<WireSource> = emptyList(),
    @SerialName("personal_amount") val personalAmount: String? = null,
    @SerialName("needs_check") val needsCheck: Boolean = false,
) {
    fun forOwner(expectedOwner: String): Posting {
        require(owner == expectedOwner) { "Ledger owner mismatch." }
        return Posting(
            id, accountId, destinationId, LedgerKind.valueOf(kind), toMinorUnits(amount),
            toMinorUnits(original), currency, date, category, description, notes, method,
            version, status == "VOIDED", sources.map { it.source }.distinct(),
            personalAmount?.let(::toMinorUnits),
            needsCheck,
        )
    }
}

internal fun Posting.toWire(owner: String) = WirePosting(
    id, owner, accountId, destinationId, kind.name, formatMinorUnits(amountMinor),
    formatMinorUnits(originalMinor), currency, date, category, description, notes, method,
    version, if (voided) "VOIDED" else "CONFIRMED", sources.map(::WireSource),
    personalAmountMinor?.let(::formatMinorUnits),
    needsCheck,
)

@Serializable
internal data class WireFacts(
    val amount: String,
    val direction: String? = null,
    val currency: String,
    val timestamp: String? = null,
    val merchant: String? = null,
    val kind: String = "payment",
    @SerialName("account_reference") val accountReference: String? = null,
    @SerialName("external_reference") val externalReference: String? = null,
)

@Serializable
internal data class WireCandidate(
    val id: String,
    val version: Int,
    val source: String,
    val status: String,
    val draft: WireDraft? = null,
    val facts: WireFacts,
    val sources: List<WireSource> = emptyList(),
    @SerialName("transaction_id") val transactionId: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
) {
    fun toDomain(): Candidate {
        val observedTimestamp = facts.timestamp?.let(::normalizeUtcTimestamp)
        val initialDate = draft?.date?.let { normalizeUtcTimestamp(it) ?: it }
            ?: observedTimestamp
            ?: ""
        val reviewDraft = draft?.copy(date = initialDate)?.toDomain() ?: PostingDraft(
            kind = if (facts.kind == "payment" && facts.direction == "credit") LedgerKind.INCOME else LedgerKind.EXPENSE,
            amount = facts.amount, currency = facts.currency, date = initialDate,
            description = when (facts.kind) {
                "refund" -> listOfNotNull("Refund", facts.merchant).joinToString(": ")
                "reversal" -> listOfNotNull("Reversal", facts.merchant).joinToString(": ")
                else -> facts.merchant.orEmpty()
            },
        )
        return Candidate(
            id, version, source, status, reviewDraft,
            sources.map { it.source }.distinct().ifEmpty { listOf(source) },
            facts.kind, facts.amount, facts.currency,
            hasObservedTimestamp = draft != null || observedTimestamp != null,
            accountReference = facts.accountReference,
        )
    }
}

@Serializable
internal data class WirePage<T>(
    val items: List<T>,
    @SerialName("has_more") val hasMore: Boolean,
    // Only populated in the encrypted local cache; absent in API responses and older caches.
    val coveredAcknowledgements: Map<String, Int> = emptyMap(),
)

@Serializable
internal data class WireRevision(val version: Int, val draft: WireDraft)

@Serializable
internal data class WireDecision(
    val version: Int, val action: String, val draft: WireDraft? = null,
    @SerialName("transaction_id") val transactionId: String? = null,
    @SerialName("other_candidate_id") val otherCandidateId: String? = null,
    @SerialName("allow_separate") val allowSeparate: Boolean = false,
    @SerialName("occurrence_id") val occurrenceId: String? = null,
)

@Serializable
internal data class WireCandidateMatch(
    @SerialName("candidate_id") val candidateId: String,
    @SerialName("transaction_id") val transactionId: String?,
    val source: String, val merchant: String?, val timestamp: String?, val reasons: List<String>,
    @SerialName("occurrence_id") val occurrenceId: String? = null,
) {
    fun toDomain() = CandidateMatch(candidateId, transactionId, source, merchant, timestamp, reasons, occurrenceId)
}

internal fun LedgerFilter.toQuery(page: Int): Map<String, String> = buildMap {
    put("page", page.toString())
    put("include_voided", "true")
    if (query.isNotBlank()) put("q", query.trim())
    if (accountId.isNotBlank()) put("account_id", accountId)
    kind?.let { put("type", it.name) }
    if (category.isNotBlank()) put("category", category.trim())
    if (from.isNotBlank()) put("date_from", from)
    if (to.isNotBlank()) put("date_to", to)
    if (minimum.isNotBlank()) put("min_amount", minimum)
    if (maximum.isNotBlank()) put("max_amount", maximum)
}

@Serializable
internal data class WireDeleteAllResult(
    @SerialName("deleted_transactions") val deletedTransactions: Int = 0,
    @SerialName("deleted_candidates") val deletedCandidates: Int = 0,
)

internal interface LedgerApi {
    @GET("transactions")
    suspend fun list(@Header("Authorization") bearer: String, @QueryMap query: Map<String, String>): WirePage<WirePosting>

    @DELETE("transactions")
    suspend fun deleteAll(@Header("Authorization") bearer: String): WireDeleteAllResult

    @GET("transactions/{id}")
    suspend fun get(@Header("Authorization") bearer: String, @Path("id") id: String): WirePosting

    @POST("transactions")
    suspend fun create(
        @Header("Authorization") bearer: String, @Header("Idempotency-Key") key: String, @Body draft: WireDraft,
    ): WirePosting

    @POST("accounts/transfer")
    suspend fun transfer(
        @Header("Authorization") bearer: String, @Header("Idempotency-Key") key: String, @Body draft: WireDraft,
    ): WirePosting

    @PATCH("transactions/{id}")
    suspend fun edit(
        @Header("Authorization") bearer: String, @Path("id") id: String,
        @Header("Idempotency-Key") key: String, @Body edit: WireRevision,
    ): WirePosting

    @DELETE("transactions/{id}")
    suspend fun void(@Header("Authorization") bearer: String, @Path("id") id: String): WirePosting

    @GET("transaction-candidates")
    suspend fun candidates(
        @Header("Authorization") bearer: String, @Query("status") status: String, @Query("page") page: Int,
    ): WirePage<WireCandidate>

    @PATCH("transaction-candidates/{id}")
    suspend fun review(
        @Header("Authorization") bearer: String, @Path("id") id: String, @Body edit: WireRevision,
    ): WireCandidate

    @POST("transaction-candidates/{id}/decisions")
    suspend fun decide(
        @Header("Authorization") bearer: String, @Path("id") id: String, @Body decision: WireDecision,
    ): WireCandidate

    @GET("transaction-candidates/{id}/matches")
    suspend fun matches(
        @Header("Authorization") bearer: String, @Path("id") id: String,
    ): List<WireCandidateMatch>
}
