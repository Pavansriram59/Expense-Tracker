package com.financetracker.data.transactions

import com.financetracker.domain.transactions.LedgerFilter
import org.junit.Assert.assertEquals
import org.junit.Test

class PostingCacheTest {
    @Test
    fun authoritativeRefreshDoesNotReinsertRemovedRowsButRetainsNewerLocalWrites() {
        val previous = posting("old")
        val newWrite = posting("new")
        val page = WirePage<WirePosting>(emptyList(), false, mapOf(previous.id to previous.version))

        assertEquals(
            listOf(newWrite),
            mergeAcknowledgements(page, listOf(previous, newWrite), LedgerFilter(), 1)?.items,
        )
    }

    @Test
    fun voidAcknowledgementHidesStaleCachedPostingAndDoesNotReappearOnRefresh() {
        val posted = posting("server")
        val tombstone = posted.copy(version = 2, status = "VOIDED")
        val filter = LedgerFilter()

        val beforeRefresh = mergeAcknowledgements(WirePage(listOf(posted), false), listOf(tombstone), filter, 1)
        val afterRefresh = mergeAcknowledgements(WirePage(emptyList(), false), listOf(tombstone), filter, 1)

        assertEquals(emptyList<WirePosting>(), beforeRefresh?.items)
        assertEquals(emptyList<WirePosting>(), afterRefresh?.items)
    }

    private fun posting(id: String) = WirePosting(
        id, "owner", "account", kind = "EXPENSE", amount = "12.00", original = "12.00",
        currency = "INR", date = "2026-12-20T00:00:00Z", version = 1, status = "CONFIRMED",
    )
}
