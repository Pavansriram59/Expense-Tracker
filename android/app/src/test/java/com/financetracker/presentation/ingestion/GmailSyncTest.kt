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
}
