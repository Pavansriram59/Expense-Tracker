package com.financetracker.data.ingestion

import com.financetracker.data.transactions.WireCandidate
import com.financetracker.data.transactions.WireFacts
import com.financetracker.data.transactions.WireSource
import com.financetracker.domain.ingestion.SmsAlertParser
import com.financetracker.domain.ingestion.SmsFacts
import java.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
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
        val message = InboxMessage(
            InboxPosition(start.toEpochMilli(), 10),
            "Rs. 800 debited from A/c *3312 to DEMO SHOP. UPI Ref 987654321012.",
            address = "AD-HDFCBK",
        )
        val personal = InboxMessage(
            InboxPosition(start.toEpochMilli(), 12),
            "Rs. 800 debited from A/c *3312 to DEMO SHOP. UPI Ref 111122223333.",
            address = "+919876543210",
        )
        val positions = mutableSetOf<InboxPosition>()
        val page = InboxScan.Page(
            listOf(
                message,
                message,
                InboxMessage(InboxPosition(1, 11), null, address = "AD-HDFCBK"),
                personal,
            ),
            null,
        )
        val result = stageSmsPage(page, SmsAlertParser()) { position, facts ->
            assertEquals("800.00", facts.amount)
            assertEquals("3312", facts.accountReference)
            positions.add(position)
        }
        assertEquals(SmsImportResult.Page(1, 1, 1, 1, null), result)
    }

    @Test
    fun filtersTransactionalSendersConservatively() {
        assertTrue(isLikelyTransactionalSender("AD-HDFCBK"))
        assertTrue(isLikelyTransactionalSender("VM-SBIINB"))
        assertTrue(isLikelyTransactionalSender("VK-ICICIT"))
        assertTrue(isLikelyTransactionalSender("AX-AXISBK"))
        assertTrue(isLikelyTransactionalSender("HDFCBK"))
        assertTrue(isLikelyTransactionalSender("AMZNIN"))
        assertTrue(isLikelyTransactionalSender("561615"))
        assertTrue(isLikelyTransactionalSender("12345"))

        assertFalse(isLikelyTransactionalSender("+919876543210"))
        assertFalse(isLikelyTransactionalSender("9876543210"))
        assertFalse(isLikelyTransactionalSender("+1 (415) 555-0199"))
        assertFalse(isLikelyTransactionalSender("09876-54321"))
        assertFalse(isLikelyTransactionalSender(null))
        assertFalse(isLikelyTransactionalSender("   "))
    }

    @Test
    fun assemblesMultipartSmsPerSenderWithoutMixingSenders() {
        val parts = listOf(
            SmsPart("AD-HDFCBK", "INR 450.00 debited from A/c XX4321 ", 1_000L),
            SmsPart("VM-SBIINB", "INR 99.00 credited to A/c XX1122.", 1_100L),
            SmsPart("AD-HDFCBK", "at DEMO CAFE. Ref REF12345.", 1_050L),
        )
        val assembled = assembleMultipartMessages(parts)
        assertEquals(2, assembled.size)
        assertEquals("AD-HDFCBK", assembled[0].sender)
        assertEquals("INR 450.00 debited from A/c XX4321 at DEMO CAFE. Ref REF12345.", assembled[0].body)
        assertEquals(1_050L, assembled[0].timestampMillis)
        assertEquals("VM-SBIINB", assembled[1].sender)
        assertEquals("INR 99.00 credited to A/c XX1122.", assembled[1].body)
    }

    @Test
    fun canonicalFactsDedupeKeyAlignsRealtimeAndInboxBackfill() {
        val facts = SmsFacts(
            amount = "800.00",
            currency = "INR",
            direction = "debit",
            kind = "payment",
            timestamp = null,
            merchant = "DEMO SHOP",
            accountReference = "3312",
            externalReference = "987654321012",
            confidence = "0.55",
        )
        val realtimeKey = canonicalSmsFingerprint("seed-1", "owner-1", facts, receivedMillis = 1_700_000_001_000L)
        val backfillKey = canonicalSmsFingerprint("seed-1", "owner-1", facts, receivedMillis = 1_700_000_045_000L)
        assertEquals(realtimeKey, backfillKey)

        val differentRef = facts.copy(externalReference = "987654321013")
        assertNotEquals(
            realtimeKey,
            canonicalSmsFingerprint("seed-1", "owner-1", differentRef, receivedMillis = 1_700_000_001_000L),
        )

        val noRef = facts.copy(externalReference = null)
        val sameMinuteA = canonicalSmsFingerprint("seed-1", "owner-1", noRef, receivedMillis = 1_700_000_000_000L)
        val sameMinuteB = canonicalSmsFingerprint("seed-1", "owner-1", noRef, receivedMillis = 1_700_000_030_000L)
        val laterMinute = canonicalSmsFingerprint("seed-1", "owner-1", noRef, receivedMillis = 1_700_000_120_000L)
        assertEquals(sameMinuteA, sameMinuteB)
        assertNotEquals(sameMinuteA, laterMinute)
    }

    @Test
    fun incomingReceiverGuardsOnOptInPermissionAndSession() = runTest {
        var ingested = 0
        var submitted = 0
        val parts = listOf(
            SmsPart("AD-HDFCBK", "INR 500.00 debited from A/c XX4321 at DEMO SHOP. Ref ABC12345.", 1_000L),
        )

        // Opt-in disabled
        assertEquals(
            0,
            processIncomingSmsParts(
                parts = parts,
                autoScanEnabled = false,
                permissionGranted = true,
                restoreSession = { com.financetracker.domain.accounts.AccountSession("owner-1", "tok") },
                ingest = { _, _, _, _ -> ingested++; true },
                submitPending = { submitted++; 1 },
            ),
        )
        // Permission revoked
        assertEquals(
            0,
            processIncomingSmsParts(
                parts = parts,
                autoScanEnabled = true,
                permissionGranted = false,
                restoreSession = { com.financetracker.domain.accounts.AccountSession("owner-1", "tok") },
                ingest = { _, _, _, _ -> ingested++; true },
                submitPending = { submitted++; 1 },
            ),
        )
        // Signed out
        assertEquals(
            0,
            processIncomingSmsParts(
                parts = parts,
                autoScanEnabled = true,
                permissionGranted = true,
                restoreSession = { null },
                ingest = { _, _, _, _ -> ingested++; true },
                submitPending = { submitted++; 1 },
            ),
        )
        assertEquals(0, ingested)
        assertEquals(0, submitted)

        // Opted in, permitted, signed in
        assertEquals(
            1,
            processIncomingSmsParts(
                parts = parts,
                autoScanEnabled = true,
                permissionGranted = true,
                restoreSession = { com.financetracker.domain.accounts.AccountSession("owner-1", "tok") },
                ingest = { _, sender, body, _ ->
                    assertEquals("AD-HDFCBK", sender)
                    assertTrue(body.contains("INR 500.00"))
                    ingested++
                    true
                },
                submitPending = { submitted++; 1 },
            ),
        )
        assertEquals(1, ingested)
        assertEquals(1, submitted)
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
