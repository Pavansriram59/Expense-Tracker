package com.financetracker.domain.transactions

import com.financetracker.data.transactions.WirePosting
import com.financetracker.data.transactions.WireSource
import com.financetracker.data.transactions.toQuery
import com.financetracker.data.transactions.toWire
import com.financetracker.presentation.transactions.LedgerPanel
import com.financetracker.presentation.transactions.ledgerTitle
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LedgerRulesTest {
    private val date = "2026-12-12T12:00:00Z"

    @Test
    fun incomeExpenseAndTransferKeepExactAmountsAndSeparateKinds() {
        for (kind in listOf(LedgerKind.INCOME, LedgerKind.EXPENSE)) {
            val draft = PostingDraft(kind, accountId = "asset", amount = "10.29", currency = "inr", date = date)
            assertNull(draft.validate())
            val wire = draft.toWire()
            assertEquals("10.29", wire.amount)
            assertEquals(kind.name, wire.kind)
            assertEquals("INR", wire.currency)
        }
        val transfer = PostingDraft(LedgerKind.TRANSFER, "asset", "wallet", "5.01", date = date)
        assertNull(transfer.validate())
        assertEquals("wallet", transfer.toWire().destinationId)
        assertNotNull(transfer.copy(destinationId = "asset").validate())
        assertNotNull(transfer.copy(amount = "0.001").validate())
    }

    @Test
    fun preservesEditedAndOriginalBalancesAndMultipleSources() {
        val entry = wire().forOwner("owner")
        assertEquals(201L, entry.amountMinor)
        assertEquals(1029L, entry.originalMinor)
        assertEquals(listOf("MANUAL", "SMS", "GMAIL"), entry.sources)
    }

    @Test(expected = IllegalArgumentException::class)
    fun refusesToExposeAnotherOwnersPosting() {
        wire().forOwner("foreign")
    }

    @Test
    fun buildsInclusiveFiltersAndRejectsReversedRanges() {
        val filter = LedgerFilter(query = "Tea", accountId = "account", kind = LedgerKind.EXPENSE,
            category = "Food", from = date, to = date, minimum = "1.00", maximum = "2.00")
        assertNull(filter.validate())
        assertEquals("2", filter.toQuery(2)["page"])
        assertEquals("EXPENSE", filter.toQuery(2)["type"])
        assertEquals("2.00", filter.toQuery(2)["max_amount"])
        assertNotNull(filter.copy(minimum = "3.00").validate())
    }

    @Test
    fun formatsDateOnlyAndTwelveHourTimeWithoutSecondsAndPreservesTimeOnDateChange() {
        val ist = ZoneId.of("Asia/Kolkata")
        val raw = "2026-12-25T06:25:53.687116Z"
        assertEquals("2026-12-25", formatTransactionDate(raw, ist))
        assertEquals("11:55 AM", formatTransactionTime(raw, ist))
        assertEquals("2026-12-25 · 11:55 AM", formatTransactionDateTime(raw, ist))
        assertEquals("Dec 25 · 11:55 AM", formatCompactTransactionDateTime(raw, ist))
        assertEquals("2026-12-25", formatCompactTransactionDateTime("2026-12-25", ist))
        assertEquals("12:00 AM", formatTransactionTime("2026-12-25T00:00:00Z", ZoneOffset.UTC))
        assertEquals("12:05 PM", formatTransactionTime("2026-12-25T12:05:59Z", ZoneOffset.UTC))
        assertEquals("6:30 PM", formatTransactionTime("2026-12-25T18:30:45Z", ZoneOffset.UTC))

        val updated = replaceDateKeepingTime("2026-12-26", raw, ist)
        assertEquals("2026-12-26T06:25:53.687116Z", updated)
        assertEquals("2026-12-26 · 11:55 AM", formatTransactionDateTime(updated, ist))
        assertEquals("2026-12-", replaceDateKeepingTime("2026-12-", raw, ist))
        assertNull(formatTransactionTime("", ist))
    }

    @Test
    fun defaultsTransactionFormattingToIstAcrossMidnightWithoutTimezoneLabels() {
        val raw = "2026-12-30T19:00:00Z"
        assertEquals("2026-12-31", formatTransactionDate(raw))
        assertEquals("12:30 AM", formatTransactionTime(raw))
        val dateTime = formatTransactionDateTime(raw)
        assertEquals("2026-12-31 · 12:30 AM", dateTime)
        assertFalse(dateTime.contains("UTC"))
        assertFalse(dateTime.contains("IST"))
        assertEquals("Dec 31 · 12:30 AM", formatCompactTransactionDateTime(raw))
    }

    @Test
    fun formatsDetailTitleForDebitCreditAndTransfer() {
        val base = wire().forOwner("owner")
        assertEquals("Debit transaction", ledgerTitle(false, LedgerPanel.Details(base.copy(kind = LedgerKind.EXPENSE))))
        assertEquals("Credit transaction", ledgerTitle(false, LedgerPanel.Details(base.copy(kind = LedgerKind.INCOME))))
        assertEquals("Transfer transaction", ledgerTitle(false, LedgerPanel.Details(base.copy(kind = LedgerKind.TRANSFER))))
    }

    private fun wire() = WirePosting(
        "tx", "owner", "asset", kind = "EXPENSE", amount = "2.01", original = "10.29",
        currency = "INR", date = date, version = 3, status = "CONFIRMED",
        sources = listOf(WireSource("MANUAL"), WireSource("SMS"), WireSource("GMAIL")),
    )
}
