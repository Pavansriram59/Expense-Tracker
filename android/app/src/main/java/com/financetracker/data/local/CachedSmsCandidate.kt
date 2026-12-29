package com.financetracker.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/** Only encrypted normalized facts are stored; the local key never leaves the device. */
@Entity(tableName = "cached_sms_candidates", primaryKeys = ["owner", "id"])
internal data class CachedSmsCandidate(
    val owner: String,
    val id: String,
    val ciphertext: ByteArray,
    val candidateId: String? = null,
)

@Dao
internal interface CachedSmsCandidateDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(row: CachedSmsCandidate): Long

    @Query("SELECT * FROM cached_sms_candidates WHERE owner = :owner AND id = :id")
    suspend fun find(owner: String, id: String): CachedSmsCandidate?

    @Query("SELECT id FROM cached_sms_candidates WHERE owner = :owner AND candidateId IS NULL ORDER BY id LIMIT :limit")
    suspend fun pending(owner: String, limit: Int): List<String>

    @Query("SELECT * FROM cached_sms_candidates WHERE owner = :owner ORDER BY id DESC LIMIT :limit")
    suspend fun listForOwner(owner: String, limit: Int): List<CachedSmsCandidate>

    @Query("UPDATE cached_sms_candidates SET candidateId = :candidateId WHERE owner = :owner AND id = :id")
    suspend fun markSubmitted(owner: String, id: String, candidateId: String)
}
