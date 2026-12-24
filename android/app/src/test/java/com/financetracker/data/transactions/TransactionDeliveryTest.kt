package com.financetracker.data.transactions

import com.financetracker.data.local.TransactionMutation
import com.financetracker.domain.transactions.TransactionSyncState
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class TransactionDeliveryTest {
    @Test
    fun networkLossAfterServerCommitReusesCreateKeyAndUnblocksEdit() = runTest {
        val queue = RecordingQueue("create" to 0, "edit" to 1)
        val attempts = mutableListOf<Triple<String, String?, Int>>()
        val committed = mutableSetOf<String>()
        var connected = false

        suspend fun run() = deliverTransactions(OWNER, queue, { connected }) { row, payload ->
            attempts += Triple(row.mutationId, row.serverId, payload.version)
            if (committed.add(row.mutationId) && row.mutationId == "create") throw IOException("Lost response")
            posting(payload.version + 1)
        }

        assertEquals(DeliveryResult.PAUSED, run())
        assertTrue(attempts.isEmpty())
        connected = true
        assertEquals(DeliveryResult.RETRY, run())
        assertEquals(TransactionSyncState.PENDING.name, queue.rows.first().state)
        assertEquals(DeliveryResult.DRAINED, run())
        assertEquals(listOf(Triple("create", null, 0), Triple("create", null, 0), Triple("edit", "server", 1)), attempts)
        assertEquals(setOf("create", "edit"), committed)
        assertTrue(queue.rows.isEmpty())
        assertTrue(TransactionSyncState.SYNCHRONIZING in queue.states)
    }

    @Test
    fun expiredSessionPausesWithoutDroppingTheHeadAndResumesForSameOwner() = runTest {
        val queue = RecordingQueue("edit" to 4)
        val expired = deliverTransactions(OWNER, queue, { true }) { _, _ -> throw httpError(401, "TOKEN_EXPIRED") }
        assertEquals(DeliveryResult.AUTH_REQUIRED, expired)
        assertEquals("edit", queue.rows.single().mutationId)
        assertEquals(TransactionSyncState.PENDING.name, queue.rows.single().state)
        assertEquals(DeliveryResult.DRAINED, deliverTransactions("other", queue, { true }) { _, _ ->
            error("Another owner must not send this queue")
        })
        assertEquals(DeliveryResult.DRAINED, deliverTransactions(OWNER, queue, { true }) { _, _ -> posting(5) })
        assertTrue(queue.rows.isEmpty())
    }

    @Test
    fun permanentFailureRequiresManualRetryAndStaleEditRemainsVisible() = runTest {
        val queue = RecordingQueue("first" to 1, "dependent" to 2)
        var attempts = 0
        suspend fun run(error: HttpException? = null) = deliverTransactions(OWNER, queue, { true }) { _, payload ->
            attempts++
            if (error != null) throw error
            posting(payload.version + 1)
        }
        assertEquals(DeliveryResult.DRAINED, run(httpError(422, "VALIDATION_ERROR")))
        assertEquals(TransactionSyncState.FAILED.name, queue.rows.first().state)
        assertEquals("VALIDATION_ERROR", queue.rows.first().errorCode)
        run()
        assertEquals(1, attempts)
        queue.mark(queue.rows.first(), TransactionSyncState.PENDING)
        assertEquals(DeliveryResult.DRAINED, run(httpError(409, "VERSION_CONFLICT")))
        assertEquals(TransactionSyncState.CONFLICT.name, queue.rows.first().state)
        assertEquals(listOf("first", "dependent"), queue.rows.map { it.mutationId })
    }

    @Test
    fun cancelledAttemptLeavesSameMutationAvailableToTheNextWorker() = runTest {
        val queue = RecordingQueue("edit" to 1)
        var cancelled = false
        try {
            deliverTransactions(OWNER, queue, { true }) { _, _ -> throw CancellationException("Worker stopped") }
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
        assertEquals(TransactionSyncState.PENDING.name, queue.rows.single().state)
        assertEquals("edit", queue.rows.single().mutationId)
    }

    @Test
    fun createReplayWithNewerServerRevisionDoesNotRebaseTheDependentEdit() = runTest {
        val queue = RecordingQueue("create" to 0, "edit" to 1)
        val result = deliverTransactions(OWNER, queue, { true }) { row, payload ->
            if (row.mutationId == "create") posting(3) else {
                assertEquals("server", row.serverId)
                assertEquals(1, payload.version)
                throw httpError(409, "VERSION_CONFLICT")
            }
        }
        assertEquals(DeliveryResult.DRAINED, result)
        assertEquals("edit", queue.rows.single().mutationId)
        assertEquals(TransactionSyncState.CONFLICT.name, queue.rows.single().state)
    }

    private class RecordingQueue(vararg versions: Pair<String, Int>) : TransactionDeliveryQueue {
        private val expected = versions.toMap()
        val rows = versions.mapIndexed { index, (key, version) ->
            TransactionMutation(index.toLong(), OWNER, "local", key, if (versions.first().second == 0 || version == 0) null else "server",
                TransactionSyncState.PENDING.name, ciphertext = byteArrayOf())
        }.toMutableList()
        val states = mutableListOf<TransactionSyncState>()
        override suspend fun next(owner: String) = rows.firstOrNull()?.takeIf {
            it.owner == owner && it.state in listOf(TransactionSyncState.PENDING.name, TransactionSyncState.SYNCHRONIZING.name)
        }
        override fun payload(mutation: TransactionMutation) = QueuedDraft(expected.getValue(mutation.mutationId),
            WireDraft("EXPENSE", "account", amount = "1.25", currency = "INR", date = DATE))
        override suspend fun mark(mutation: TransactionMutation, state: TransactionSyncState, code: String?) {
            states += state
            val index = rows.indexOfFirst { it.mutationId == mutation.mutationId }
            rows[index] = rows[index].copy(state = state.name, errorCode = code)
        }
        override suspend fun acknowledge(mutation: TransactionMutation, result: WirePosting) {
            rows.removeAll { it.mutationId == mutation.mutationId }
            rows.indices.forEach { index -> rows[index] = rows[index].copy(serverId = result.id) }
        }
    }

    companion object {
        private const val OWNER = "synthetic-owner"
        private const val DATE = "2026-12-17T00:00:00Z"

        private fun posting(version: Int) =
            WirePosting("server", OWNER, "account", kind = "EXPENSE", amount = "1.25", original = "1.25",
                currency = "INR", date = DATE, version = version, status = "CONFIRMED")

        private fun httpError(status: Int, code: String) = HttpException(
            Response.error<WirePosting>(status, """{"code":"$code"}""".toResponseBody()),
        )
    }
}
