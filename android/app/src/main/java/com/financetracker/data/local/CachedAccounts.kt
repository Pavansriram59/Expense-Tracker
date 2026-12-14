package com.financetracker.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "cached_accounts", primaryKeys = ["owner", "id"])
internal data class CachedAccount(val owner: String, val id: String, val ciphertext: ByteArray)

@Dao
internal interface CachedAccountDao {
    @Query("SELECT * FROM cached_accounts WHERE owner = :owner")
    fun observe(owner: String): Flow<List<CachedAccount>>

    @Query("DELETE FROM cached_accounts WHERE owner = :owner")
    suspend fun clear(owner: String)

    @Upsert
    suspend fun upsert(rows: List<CachedAccount>)
}
