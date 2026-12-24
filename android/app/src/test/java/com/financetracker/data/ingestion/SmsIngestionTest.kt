package com.financetracker.data.ingestion

import com.financetracker.data.transactions.WireCandidate
import com.financetracker.data.transactions.WireFacts
import com.financetracker.data.transactions.WireSource
import com.financetracker.domain.ingestion.SmsAlertParser
import java.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SmsIngestionTest {
    private val start = Instant.parse("2026-02-01T00:00:00Z")
    private val end = start.plusSeconds(3600)

    @Test
    fun deniedAndRevokedPermissionsDoNotBreakThePipeline() = runTest {
        val denied = PermissionAwareSmsInbox({ false }) { _, _, _ -> error("Inbox should not be queried") }
        val revoked = PermissionAwareSmsInbox({ true }) { _, _, _ -> throw SecurityException() }
        for (inbox in listOf(denied, revoked)) {
            val result = stageSmsPage(inbox.read(start, end, null), SmsAlertParser()) { _, _ ->
                error("An unavailable inbox should not stage anything")
            }
            assertEquals(SmsImportResult.Unavailable, result)
        }
    }

    @Test
    fun replayStagesOnlyOneSmsCandidate() = runTest {
        val message = InboxMessage(InboxPosition(start.toEpochMilli(), 10),
            "Rs. 800 debited from A/c *3312 to DEMO SHOP. UPI Ref 987654321012.")
        val positions = mutableSetOf<InboxPosition>()
        val page = InboxScan.Page(listOf(message, message, InboxMessage(InboxPosition(1, 11), null)), null)
        val result = stageSmsPage(page, SmsAlertParser()) { position, facts ->
            assertEquals("800.00", facts.amount)
            assertEquals("3312", facts.accountReference)
            positions.add(position)
        }
        assertEquals(SmsImportResult.Page(1, 1, 0, 1, null), result)
    }

    @Test
    fun candidateWireFormatOmitsRawAndLocalOnlyMetadata() {
        val payload = SmsCandidateDelivery("synthetic-namespace", "synthetic-id", "0.55",
            WireFacts(amount = "800.00", direction = "debit", currency = "INR"), source = "SMS")
        val json = Json.parseToJsonElement(Json.encodeToString(SmsCandidateDelivery.serializer(), payload)).jsonObject
        assertEquals(setOf("namespace", "message_id", "confidence", "facts", "source"), json.keys)
        assertEquals(setOf("amount", "direction", "currency"), json.getValue("facts").jsonObject.keys)
        assertFalse(json.toString().contains("body"))

        val candidate = WireCandidate("synthetic-id", 1, "GMAIL", "PENDING",
            facts = WireFacts(amount = "250.00", currency = "INR", kind = "reversal"),
            sources = listOf(WireSource("GMAIL"), WireSource("SMS"), WireSource("SMS")))
        assertEquals("", candidate.toDomain().draft.date)
        assertEquals(listOf("GMAIL", "SMS"), candidate.toDomain().sources)
    }
}
