package com.financetracker.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "transaction_mutations",
    indices = [
        Index(value = ["mutationId"], unique = true),
        Index(value = ["owner", "localId", "sequence"]),
    ],
)
internal data class TransactionMutation(
    @PrimaryKey(autoGenerate = true) val sequence: Long = 0,
    val owner: String,
    val localId: String,
    val mutationId: String,
    val serverId: String?,
    val state: String,
    val errorCode: String? = null,
    val ciphertext: ByteArray,
)

@Entity(
    tableName = "transaction_acknowledgements", primaryKeys = ["owner", "localId"],
    indices = [Index(value = ["owner", "serverId"], unique = true)],
)
internal data class TransactionAcknowledgement(
    val owner: String,
    val localId: String,
    val serverId: String,
    val ciphertext: ByteArray,
)

@Dao
internal interface TransactionOutboxDao {
    @Query("SELECT * FROM transaction_mutations WHERE owner = :owner ORDER BY sequence")
    fun observeMutations(owner: String): Flow<List<TransactionMutation>>

    @Query("SELECT * FROM transaction_acknowledgements WHERE owner = :owner")
    fun observeAcknowledgements(owner: String): Flow<List<TransactionAcknowledgement>>

    @Query("SELECT * FROM transaction_acknowledgements WHERE owner = :owner AND (localId = :id OR serverId = :id)")
    suspend fun acknowledgement(owner: String, id: String): TransactionAcknowledgement?

    @Query("SELECT * FROM transaction_mutations WHERE owner = :owner AND localId = :localId ORDER BY sequence")
    suspend fun chain(owner: String, localId: String): List<TransactionMutation>

    @Query(
        """SELECT * FROM transaction_mutations AS head
            WHERE head.owner = :owner AND head.state IN ('PENDING', 'SYNCHRONIZING')
            AND NOT EXISTS (
                SELECT 1 FROM transaction_mutations AS previous
                WHERE previous.owner = head.owner AND previous.localId = head.localId
                AND previous.sequence < head.sequence
            )
            ORDER BY head.sequence LIMIT 1""",
    )
    suspend fun next(owner: String): TransactionMutation?

    @Insert
    suspend fun insert(mutation: TransactionMutation)

    @Upsert
    suspend fun acknowledge(row: TransactionAcknowledgement)

    @Query("UPDATE transaction_mutations SET serverId = :serverId WHERE owner = :owner AND localId = :localId")
    suspend fun bindServerId(owner: String, localId: String, serverId: String)

    @Query(
        "UPDATE transaction_mutations SET state = :state, errorCode = :code " +
            "WHERE owner = :owner AND mutationId = :mutationId",
    )
    suspend fun setState(owner: String, mutationId: String, state: String, code: String?)

    @Query("UPDATE transaction_mutations SET state = 'PENDING' WHERE owner = :owner AND state = 'SYNCHRONIZING'")
    suspend fun resetInterrupted(owner: String)

    @Query("DELETE FROM transaction_mutations WHERE owner = :owner AND mutationId = :mutationId")
    suspend fun remove(owner: String, mutationId: String)

    @Query("DELETE FROM transaction_mutations WHERE owner = :owner AND localId = :localId")
    suspend fun removeChain(owner: String, localId: String)
}
