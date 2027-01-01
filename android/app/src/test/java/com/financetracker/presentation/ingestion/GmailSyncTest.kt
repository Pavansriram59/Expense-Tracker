package com.financetracker.presentation.ingestion

import com.financetracker.data.ingestion.GmailBatch
import com.financetracker.data.ingestion.GmailSyncRequest
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class GmailSyncTest {
    @Test
    fun resumesCanonicalBatchAndStopsAtReauthorization() = runTest {
        val calls = mutableListOf<GmailSyncRequest>()
        val result = advanceGmail(GmailSyncRequest("client", "incremental"), { request ->
            calls += request
            GmailBatch("server", if (calls.size == 1) "running" else "reauthorization_required",
                "incremental", "history", "2026-12-11", "2026-12-18", staged = 0, duplicates = 0, skipped = 0, failed = 0)
        }, {})
        assertEquals(listOf(GmailSyncRequest("client", "incremental"), GmailSyncRequest("server")), calls)
        assertEquals("reauthorization_required", result.status)
    }

    @Test
    fun validatesReturnOriginFlowAndConsentEndpoint() {
        val id = "6d4b587e-c243-44a1-9cee-d09541e83393"
        val fragment = "#flow_id=$id&status=authorized&result=" + "x".repeat(43)
        assertEquals(id, parseGmailReturn("https://links.example.test/gmail$fragment", "links.example.test")?.flowId)
        assertNull(parseGmailReturn("https://links.example.test.evil/gmail$fragment", "links.example.test"))
        assertNull(parseGmailReturn("https://links.example.test/gmail$fragment&status=denied", "links.example.test"))
        assertNull(gmailConsentUrl("https://accounts.google.com.evil/o/oauth2/v2/auth"))
        assertFalse(gmailFlowIsCurrent(id, "another", "2026-12-18T00:00:00Z", id, "owner", Instant.parse("2026-12-17T00:00:00Z")))
    }

    @Test
    fun formatsHistoricalImportRangesAndBatchStats() {
        assertEquals("Dec 1 – Dec 25, 2026", formatImportRange("2026-12-01", "2026-12-25"))
        assertEquals("Dec 28, 2026 – Jan 2, 2027", formatImportRange("2026-12-28", "2027-01-02"))
        assertEquals("bad to dates", formatImportRange("bad", "dates"))

        val withAll = GmailBatch("1", "completed_with_errors", "historical", "historical", "2026-12-01", "2026-12-25",
            pages = 12, staged = 27, duplicates = 15, skipped = 1, failed = 13)
        assertEquals("Dec 1 – Dec 25, 2026", formatBatchTitle(withAll))
        assertEquals("27 new · 15 dup · 1 skipped · 13 failed", formatBatchStats(withAll))

        val sparse = GmailBatch("2", "completed_with_errors", "historical", "history", "2026-12-18", "2026-12-25",
            pages = 4, staged = 15, duplicates = 0, skipped = 0, failed = 4)
        assertEquals("New messages", formatBatchTitle(sparse))
        assertEquals("15 new · 4 failed", formatBatchStats(sparse))

        val empty = GmailBatch("3", "completed", "incremental", "history", "2026-12-25", "2026-12-25",
            pages = 1, staged = 0, duplicates = 0, skipped = 0, failed = 0)
        assertEquals("0 new · 0 failed", formatBatchStats(empty))
    }
}
