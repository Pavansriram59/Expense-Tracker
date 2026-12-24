package com.financetracker.domain.transactions

import com.financetracker.data.transactions.WirePosting
import com.financetracker.data.transactions.WireSource
import com.financetracker.data.transactions.toQuery
import com.financetracker.data.transactions.toWire
import org.junit.Assert.assertEquals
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

    private fun wire() = WirePosting(
        "tx", "owner", "asset", kind = "EXPENSE", amount = "2.01", original = "10.29",
        currency = "INR", date = date, version = 3, status = "CONFIRMED",
        sources = listOf(WireSource("MANUAL"), WireSource("SMS"), WireSource("GMAIL")),
    )
}
