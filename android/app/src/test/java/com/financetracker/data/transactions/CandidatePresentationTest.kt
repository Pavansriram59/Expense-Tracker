package com.financetracker.data.transactions

import org.junit.Assert.assertEquals
import org.junit.Test

class CandidatePresentationTest {
    @Test
    fun confirmedReviewCopyRetainsImportedAmountAndBothSourcesAfterDraftEdit() {
        val candidate = WireCandidate(
            id = "synthetic", version = 2, source = "SMS", status = "PENDING",
            draft = WireDraft("EXPENSE", "account", amount = "98.00", currency = "USD",
                date = "2026-01-01T00:00:00Z"),
            facts = WireFacts(amount = "100.00", currency = "INR"),
            sources = listOf(WireSource("SMS"), WireSource("GMAIL"), WireSource("SMS")),
        ).toDomain()

        assertEquals("100.00", candidate.originalAmount)
        assertEquals("INR", candidate.originalCurrency)
        assertEquals("98.00", candidate.draft.amount)
        assertEquals("USD", candidate.draft.currency)
        assertEquals(listOf("SMS", "GMAIL"), candidate.sources)
    }
}
