package com.financetracker.domain.transactions

import com.financetracker.domain.accounts.formatMinorUnits

/** Filter tabs supported by the on-device import and SMS search view. */
internal enum class ImportSearchFilter { ALL, IMPORTED, PENDING, SMS }

/** Encrypted, normalized on-device SMS observation (contains no raw SMS body). */
internal data class LocalSmsObservation(
    val id: String,
    val merchant: String?,
    val amount: String,
    val currency: String,
    val direction: String?,
    val kind: String,
    val timestamp: String?,
    val accountReference: String?,
    val externalReference: String?,
    val submitted: Boolean,
)

/** Unified local search index across cached imported postings, candidates, and SMS observations. */
internal data class ImportSearchSnapshot(
    val importedTransactions: List<Posting> = emptyList(),
    val candidates: List<Candidate> = emptyList(),
    val smsObservations: List<LocalSmsObservation> = emptyList(),
) {
    val isEmpty: Boolean
        get() = importedTransactions.isEmpty() && candidates.isEmpty() && smsObservations.isEmpty()
}

/** One matched row rendered by the search results list. */
internal sealed interface ImportSearchResult {
    val key: String

    data class TransactionMatch(val posting: Posting) : ImportSearchResult {
        override val key: String get() = "tx:${posting.id}"
    }

    data class CandidateMatchRow(val candidate: Candidate) : ImportSearchResult {
        override val key: String get() = "cand:${candidate.id}"
    }

    data class SmsMatch(val observation: LocalSmsObservation) : ImportSearchResult {
        override val key: String get() = "sms:${observation.id}"
    }
}

/** Returns true when a ledger posting originated from an import source rather than purely manual entry. */
internal fun Posting.isImportedSource(): Boolean =
    sources.any { source -> !source.equals("MANUAL", ignoreCase = true) }

/** Filters the local snapshot using a case-insensitive query and the selected source filter. */
internal fun filterImportSearch(
    snapshot: ImportSearchSnapshot,
    rawQuery: String,
    filter: ImportSearchFilter,
): List<ImportSearchResult> {
    val terms = rawQuery.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val results = mutableListOf<ImportSearchResult>()

    if (filter == ImportSearchFilter.ALL || filter == ImportSearchFilter.IMPORTED) {
        snapshot.importedTransactions
            .filter { posting -> matchesTerms(terms, posting.searchableText()) }
            .forEach { results.add(ImportSearchResult.TransactionMatch(it)) }
    }

    if (filter == ImportSearchFilter.ALL || filter == ImportSearchFilter.PENDING) {
        snapshot.candidates
            .filter { candidate -> matchesTerms(terms, candidate.searchableText()) }
            .forEach { results.add(ImportSearchResult.CandidateMatchRow(it)) }
    }

    if (filter == ImportSearchFilter.ALL || filter == ImportSearchFilter.SMS) {
        snapshot.smsObservations
            .filter { sms -> matchesTerms(terms, sms.searchableText()) }
            .forEach { results.add(ImportSearchResult.SmsMatch(it)) }
    }

    return results
}

private fun matchesTerms(terms: List<String>, fields: List<String>): Boolean {
    if (terms.isEmpty()) return true
    val haystack = fields.joinToString(" ").lowercase()
    return terms.all { term -> haystack.contains(term) }
}

private fun Posting.searchableText(): List<String> = buildList {
    description?.let(this::add)
    notes?.let(this::add)
    category?.let(this::add)
    method?.let(this::add)
    add(currency)
    add(formatMinorUnits(amountMinor))
    add(date)
    addAll(sources)
}

private fun Candidate.searchableText(): List<String> = buildList {
    add(draft.description)
    add(draft.notes)
    add(draft.category)
    add(draft.method)
    add(originalCurrency)
    add(originalAmount)
    add(draft.date)
    add(status)
    add(observationKind)
    addAll(sources)
}

private fun LocalSmsObservation.searchableText(): List<String> = buildList {
    merchant?.let(this::add)
    add(amount)
    add(currency)
    direction?.let(this::add)
    add(kind)
    timestamp?.let(this::add)
    accountReference?.let(this::add)
    externalReference?.let(this::add)
    add("sms")
}

/** Reads only encrypted, owner-scoped local caches; performs no network or raw-SMS access. */
internal fun interface ImportSearchRepository {
    suspend fun load(owner: String): ImportSearchSnapshot
}
