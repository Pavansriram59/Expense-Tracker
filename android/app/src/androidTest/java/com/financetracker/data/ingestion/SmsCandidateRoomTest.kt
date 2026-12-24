package com.financetracker.data.ingestion

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.financetracker.data.local.CachedSmsCandidate
import com.financetracker.data.local.FinanceDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmsCandidateRoomTest {
    @Test
    fun roomKeepsTheFirstDeliveryAndIsolatesOwners(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, FinanceDatabase::class.java).build()
        try {
            val dao = database.cachedSmsCandidates()
            val row = CachedSmsCandidate("owner-1", "synthetic-delivery", byteArrayOf(1))
            assertNotEquals(-1L, dao.insertIfAbsent(row))
            assertEquals(-1L, dao.insertIfAbsent(row.copy(ciphertext = byteArrayOf(2))))
            assertEquals(listOf("synthetic-delivery"), dao.pending("owner-1", 5))
            assertNull(dao.find("owner-2", row.id))
            assertEquals(1.toByte(), dao.find("owner-1", row.id)?.ciphertext?.single())
            assertNotEquals(-1L, dao.insertIfAbsent(row.copy(owner = "owner-2")))
            dao.markSubmitted("owner-1", row.id, "synthetic-backend-id")
            assertEquals(emptyList<String>(), dao.pending("owner-1", 5))
            assertEquals(listOf("synthetic-delivery"), dao.pending("owner-2", 5))
        } finally {
            database.close()
        }
    }
}
