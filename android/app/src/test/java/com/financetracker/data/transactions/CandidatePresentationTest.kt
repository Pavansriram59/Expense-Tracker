package com.financetracker.data.transactions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
            createdAt = "2026-01-02T00:00:00Z",
        ).toDomain()

        assertEquals("100.00", candidate.originalAmount)
        assertEquals("INR", candidate.originalCurrency)
        assertEquals("98.00", candidate.draft.amount)
        assertEquals("USD", candidate.draft.currency)
        assertEquals("2026-01-01T00:00:00Z", candidate.draft.date)
        assertTrue(candidate.hasObservedTimestamp)
        assertEquals(listOf("SMS", "GMAIL"), candidate.sources)
    }

    @Test
    fun fallsBackToNormalizedImportTimeWhenAlertTimestampIsMissing() {
        val candidate = WireCandidate(
            id = "gmail-no-ts", version = 1, source = "GMAIL", status = "PENDING",
            facts = WireFacts(amount = "272.00", currency = "INR", direction = "debit",
                timestamp = null, merchant = "HDFC Bank"),
            createdAt = "2026-12-29T15:57:00+05:30",
        ).toDomain()

        assertEquals("2026-12-29T10:27:00Z", candidate.draft.date)
        assertFalse(candidate.hasObservedTimestamp)
    }

    @Test
    fun prefersObservedTimestampOverImportTime() {
        val candidate = WireCandidate(
            id = "gmail-with-ts", version = 1, source = "GMAIL", status = "PENDING",
            facts = WireFacts(amount = "272.00", currency = "INR", direction = "debit",
                timestamp = "2026-12-28T10:00:00+05:30", merchant = "DEMO STORE", accountReference = "4321"),
            createdAt = "2026-12-29T10:27:00Z",
        ).toDomain()

        assertEquals("2026-12-28T04:30:00Z", candidate.draft.date)
        assertEquals("4321", candidate.accountReference)
        assertTrue(candidate.hasObservedTimestamp)
    }
}
