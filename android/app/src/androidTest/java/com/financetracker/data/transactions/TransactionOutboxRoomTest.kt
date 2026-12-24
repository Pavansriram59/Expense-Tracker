package com.financetracker.data.transactions

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.financetracker.data.local.AccountCipher
import com.financetracker.data.local.FinanceDatabase
import com.financetracker.data.local.TransactionOutboxMigration
import com.financetracker.domain.transactions.TransactionSyncState
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransactionOutboxRoomTest {
    @Test
    fun migrationAndDatabaseReopenPreserveOfflineCreateAndDependentEdit(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "outbox-test-${UUID.randomUUID()}.db"
        try {
            writeLegacyCache(context, name)
            Room.databaseBuilder(context, FinanceDatabase::class.java, name)
                .addMigrations(TransactionOutboxMigration).build().withDatabase { database ->
                    val queue = RoomTransactionOutbox(database, AccountCipher())
                    val cached = database.cachedLedger().observe("owner", "legacy").first()
                    assertEquals(1, cached?.ciphertext?.size)
                    queue.create("owner", "creation-key", sample)
                    val local = queue.observe("owner").first().single().posting
                    queue.edit("owner", local, sample.copy(amount = "13.50"))
                    val head = checkNotNull(queue.next("owner"))
                    assertFalse(head.ciphertext.decodeToString().contains("Synthetic draft"))
                    queue.mark(head, TransactionSyncState.SYNCHRONIZING)
                }
            Room.databaseBuilder(context, FinanceDatabase::class.java, name).build().withDatabase { database ->
                val queue = RoomTransactionOutbox(database, AccountCipher())
                database.transactionOutbox().resetInterrupted("owner")
                assertNull(queue.next("different-owner"))
                val saved = queue.observe("owner").first().single()
                assertEquals(TransactionSyncState.PENDING, saved.state)
                assertEquals(1350L, saved.posting.amountMinor)
                assertEquals(2, saved.queuedCount)
                val attempts = mutableListOf<Pair<String?, Int>>()
                assertEquals(DeliveryResult.DRAINED, deliverTransactions("owner", queue, { true }) { row, payload ->
                    attempts += row.serverId to payload.version
                    serverPosting(payload)
                })
                assertEquals(listOf(null to 0, "server-id" to 1), attempts)
                assertTrue(queue.observe("owner").first().isEmpty())
                assertEquals("13.50", queue.cachedResult("owner", "server-id")?.amount)
                val acknowledged = checkNotNull(queue.cachedResult("owner", "server-id"))
                queue.rememberVoid("owner", acknowledged.copy(version = 3, status = "VOIDED"))
                assertEquals("VOIDED", queue.cachedResult("owner", "creation-key")?.status)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun aRejectedHeadBlocksItsChainButNotAnotherTransaction(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        Room.inMemoryDatabaseBuilder(context, FinanceDatabase::class.java).build().withDatabase { database ->
            val queue = RoomTransactionOutbox(database, AccountCipher())
            queue.create("owner", "first", sample)
            queue.edit("owner", queue.observe("owner").first().single().posting, sample.copy(amount = "15.00"))
            queue.create("owner", "independent", sample)
            val first = checkNotNull(queue.next("owner"))
            queue.mark(first, TransactionSyncState.FAILED, "INSUFFICIENT_FUNDS")
            assertEquals("independent", queue.next("owner")?.mutationId)
            val failed = queue.observe("owner").first().first()
            queue.retry("owner", failed)
            assertEquals("first", queue.next("owner")?.mutationId)
            assertEquals(2, queue.observe("owner").first().first().queuedCount)
        }
    }

    private fun writeLegacyCache(context: Context, name: String) {
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { database ->
            database.execSQL("CREATE TABLE schema_anchor (id INTEGER NOT NULL PRIMARY KEY)")
            for (table in listOf("cached_accounts", "cached_ledger_pages", "cached_sms_candidates")) {
                val candidateId = if (table == "cached_sms_candidates") ", candidateId TEXT" else ""
                database.execSQL("CREATE TABLE $table (owner TEXT NOT NULL, id TEXT NOT NULL, " +
                    "ciphertext BLOB NOT NULL$candidateId, PRIMARY KEY(owner, id))")
            }
            database.execSQL("INSERT INTO cached_ledger_pages VALUES (?, ?, ?)", arrayOf("owner", "legacy", byteArrayOf(1)))
            database.version = 4
        }
    }

    private val sample = WireDraft("EXPENSE", "test-bank", amount = "12.00", currency = "INR",
        date = "2026-12-17T00:00:00Z", notes = "Synthetic draft")

    private inline fun FinanceDatabase.withDatabase(test: (FinanceDatabase) -> Unit) {
        try {
            test(this)
        } finally {
            close()
        }
    }

    private fun serverPosting(payload: QueuedDraft) = WirePosting(
        "server-id", "owner", payload.draft.accountId, kind = payload.draft.kind, amount = payload.draft.amount,
        original = sample.amount, currency = sample.currency, date = sample.date,
        version = payload.version + 1, status = "CONFIRMED",
    )
}
