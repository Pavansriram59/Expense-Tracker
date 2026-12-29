package com.financetracker.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "cached_ledger_pages", primaryKeys = ["owner", "id"])
internal data class CachedLedgerPage(val owner: String, val id: String, val ciphertext: ByteArray)

@Dao
internal interface CachedLedgerDao {
    @Query("SELECT * FROM cached_ledger_pages WHERE owner = :owner AND id = :id")
    fun observe(owner: String, id: String): Flow<CachedLedgerPage?>

    @Query("SELECT * FROM cached_ledger_pages WHERE owner = :owner")
    suspend fun listForOwner(owner: String): List<CachedLedgerPage>

    @Upsert
    suspend fun upsert(page: CachedLedgerPage)
}
