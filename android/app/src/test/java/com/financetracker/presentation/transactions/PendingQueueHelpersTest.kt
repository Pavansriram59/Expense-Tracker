package com.financetracker.presentation.transactions

import com.financetracker.domain.transactions.Candidate
import com.financetracker.domain.transactions.LedgerKind
import com.financetracker.domain.transactions.PostingDraft
import org.junit.Assert.assertEquals
import org.junit.Test

class PendingQueueHelpersTest {
    @Test
    fun formatsGroupedCurrencyAmountsWithExactDecimals() {
        assertEquals("₹50,000.00", formatGroupedCurrencyAmount("INR", "50000.00"))
        assertEquals("₹1,593.00", formatGroupedCurrencyAmount("INR", "1593.00"))
        assertEquals("₹12,34,567.89", formatGroupedCurrencyAmount("INR", "1234567.89"))
        assertEquals("$1,250.50", formatGroupedCurrencyAmount("USD", "1250.50"))
        assertEquals("-₹500.00", formatGroupedCurrencyAmount("INR", "-500.00"))
        assertEquals("AUD 1,000.00", formatGroupedCurrencyAmount("AUD", "1000.00"))
    }

    @Test
    fun groupsCandidatesByIstDateNewestFirstWithUndatedLast() {
        val dec25Morning = candidate("1", "2026-12-25T06:25:00Z") // 11:55 AM IST on Dec 25
        val dec26Ist = candidate("2", "2026-12-25T20:00:00Z")     // 1:30 AM IST on Dec 26
        val blankDate = candidate("3", "")
        val invalidDate = candidate("4", "not-a-date")

        val groups = groupCandidatesByIstDate(listOf(dec25Morning, blankDate, dec26Ist, invalidDate))
        assertEquals(listOf("DEC 26, 2026", "DEC 25, 2026", "UNDATED"), groups.map { it.label })
        assertEquals(listOf("2"), groups[0].items.map { it.id })
        assertEquals(listOf("1"), groups[1].items.map { it.id })
        assertEquals(listOf("3", "4"), groups[2].items.map { it.id })
    }

    @Test
    fun formatsCandidateTimeAndSourceLabels() {
        assertEquals("11:55 AM", formatCandidateTime("2026-12-25T06:25:00Z"))
        assertEquals("", formatCandidateTime(""))
        assertEquals("", formatCandidateTime("bad-timestamp"))
        assertEquals("Gmail, SMS", formatCandidateSources(listOf("GMAIL", "SMS", "GMAIL")))
    }

    @Test
    fun exposesOnlyPendingAndRejectedReviewTabsAndNormalizesConfirmed() {
        assertEquals(listOf("PENDING", "REJECTED"), PendingReviewStatusTabs)
        assertEquals("PENDING", normalizePendingReviewStatus("PENDING"))
        assertEquals("PENDING", normalizePendingReviewStatus("CONFIRMED"))
        assertEquals("REJECTED", normalizePendingReviewStatus("REJECTED"))
        assertEquals("REJECTED", normalizePendingReviewStatus("DUPLICATE"))
    }

    private fun candidate(id: String, date: String) = Candidate(
        id = id,
        version = 1,
        source = "GMAIL",
        status = "PENDING",
        draft = PostingDraft(LedgerKind.EXPENSE, "acc", amount = "100.00", currency = "INR", date = date),
    )
}
