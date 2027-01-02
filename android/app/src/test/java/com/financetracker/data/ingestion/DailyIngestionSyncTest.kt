package com.financetracker.data.ingestion

import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.ingestion.SmsSyncResult
import com.financetracker.domain.transactions.IstZone
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class DailyIngestionSyncTest {
    @Test
    fun computesDelayToNextMidnightIst() {
        // 2027-01-01 23:00 IST == 2027-01-01T17:30:00Z -> 1 hour (3,600,000 ms)
        assertEquals(
            3_600_000L,
            millisUntilNextMidnightIst(Instant.parse("2027-01-01T17:30:00Z"), IstZone),
        )
        // 2027-01-02 00:00:00 IST == 2027-01-01T18:30:00Z -> 24 hours (86,400,000 ms)
        assertEquals(
            86_400_000L,
            millisUntilNextMidnightIst(Instant.parse("2027-01-01T18:30:00Z"), IstZone),
        )
        // 2027-01-02 00:30 IST == 2027-01-01T19:00:00Z -> 23.5 hours (84,600,000 ms)
        assertEquals(
            84_600_000L,
            millisUntilNextMidnightIst(Instant.parse("2027-01-01T19:00:00Z"), IstZone),
        )
    }

    @Test
    fun skipsSyncWhenSignedOut() = runTest {
        var gmailCalled = false
        var smsCalled = false
        val outcome = executeDailyIngestionSync(
            restoreSession = { null },
            clearSession = {},
            syncGmail = {
                gmailCalled = true
                GmailStatus("connected") to null
            },
            syncSms = {
                smsCalled = true
                SmsSyncResult(true, 0)
            },
        )
        assertEquals(DailySyncOutcome.Complete, outcome)
        assertFalse(gmailCalled)
        assertFalse(smsCalled)
    }

    @Test
    fun isolatesGmailFailureAndStillRunsSms() = runTest {
        val session = AccountSession("owner-1", "token-1")
        var smsCalled = false
        val outcome = executeDailyIngestionSync(
            restoreSession = { session },
            clearSession = {},
            syncGmail = { throw IOException("Cold start timeout") },
            syncSms = {
                smsCalled = true
                SmsSyncResult(inboxAvailable = true, submitted = 2)
            },
        )
        assertTrue(smsCalled)
        assertEquals(DailySyncOutcome.Retry, outcome)
    }

    @Test
    fun treatsDisabledOrReauthGmailAsNonRetryable() = runTest {
        val session = AccountSession("owner-1", "token-1")
        val disabled = HttpException(
            Response.error<Any>(
                503,
                """{"code":"GMAIL_IMPORT_DISABLED"}""".toResponseBody("application/json".toMediaType()),
            ),
        )
        var smsCalled = false
        val outcome = executeDailyIngestionSync(
            restoreSession = { session },
            clearSession = {},
            syncGmail = { throw disabled },
            syncSms = {
                smsCalled = true
                SmsSyncResult(inboxAvailable = false, submitted = 0)
            },
        )
        assertTrue(smsCalled)
        assertEquals(DailySyncOutcome.Complete, outcome)
    }

    @Test
    fun retriesOnTransientHttp503FromColdStart() = runTest {
        val session = AccountSession("owner-1", "token-1")
        val transient = HttpException(
            Response.error<Any>(503, "Service Unavailable".toResponseBody("text/plain".toMediaType())),
        )
        val outcome = executeDailyIngestionSync(
            restoreSession = { session },
            clearSession = {},
            syncGmail = { throw transient },
            syncSms = { SmsSyncResult(inboxAvailable = false, submitted = 0) },
        )
        assertEquals(DailySyncOutcome.Retry, outcome)
    }

    @Test
    fun retriesWhenGmailReturnsRetryWait() = runTest {
        val session = AccountSession("owner-1", "token-1")
        val batch = GmailBatch(
            id = "b1",
            status = "retry_wait",
            mode = "incremental",
            stage = "history",
            from = "2027-01-01",
            to = "2027-01-02",
            staged = 0,
            duplicates = 0,
            skipped = 0,
            failed = 0,
        )
        val outcome = executeDailyIngestionSync(
            restoreSession = { session },
            clearSession = {},
            syncGmail = { GmailStatus("connected") to batch },
            syncSms = { SmsSyncResult(inboxAvailable = false, submitted = 0) },
        )
        assertEquals(DailySyncOutcome.Retry, outcome)
    }
}
