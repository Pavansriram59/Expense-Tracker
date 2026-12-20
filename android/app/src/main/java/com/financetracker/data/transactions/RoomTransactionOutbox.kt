package com.financetracker.data.transactions

import androidx.room.withTransaction
import com.financetracker.data.local.AccountCipher
import com.financetracker.data.local.FinanceDatabase
import com.financetracker.data.local.TransactionAcknowledgement
import com.financetracker.data.local.TransactionMutation
import com.financetracker.domain.transactions.LedgerFailure
import com.financetracker.domain.transactions.LocalTransactionChange
import com.financetracker.domain.transactions.Posting
import com.financetracker.domain.transactions.TransactionSyncState
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class QueuedDraft(val version: Int, val draft: WireDraft, val original: WirePosting? = null) {
    fun preview(owner: String, id: String): Posting {
        val snapshot = WirePosting(
            id, owner, draft.accountId, draft.destinationId, draft.kind, draft.amount,
            original?.original ?: draft.amount, draft.currency, draft.date, draft.category,
            draft.description, draft.notes, draft.method, version + 1, "CONFIRMED",
            original?.sources ?: listOf(WireSource("MANUAL")),
        )
        return snapshot.forOwner(owner)
    }
}

/** Keeps encrypted drafts and acknowledgement snapshots scoped to the active owner. */
@Singleton
internal class RoomTransactionOutbox @Inject constructor(
    private val database: FinanceDatabase,
    private val cipher: AccountCipher,
) : TransactionDeliveryQueue {
    private val dao = database.transactionOutbox()

    fun observe(owner: String) = dao.observeMutations(owner).map { rows ->
        rows.groupBy { it.localId }.values.map { chain ->
            val head = chain.first()
            LocalTransactionChange(
                payload(chain.last()).preview(owner, head.localId),
                head.serverId, head.mutationId, TransactionSyncState.valueOf(head.state),
                head.errorCode, chain.size,
            )
        }
    }.flowOn(Dispatchers.IO)

    fun observeAcknowledgements(owner: String) = dao.observeAcknowledgements(owner).map { rows ->
        rows.map(::decodeAcknowledgement)
    }.flowOn(Dispatchers.IO)

    suspend fun cachedResult(owner: String, id: String) =
        dao.acknowledgement(owner, id)?.let(::decodeAcknowledgement)

    suspend fun create(owner: String, key: String, draft: WireDraft) = database.withTransaction {
        // A repeated local Save after a process interruption must not reinsert an acknowledged creation.
        if (dao.acknowledgement(owner, key) == null && dao.chain(owner, key).isEmpty()) {
            dao.insert(record(owner, key, key, null, QueuedDraft(0, draft)))
        }
    }

    suspend fun edit(owner: String, posting: Posting, draft: WireDraft) = database.withTransaction {
        val acknowledged = dao.acknowledgement(owner, posting.id)
        val localId = acknowledged?.localId ?: posting.id
        val chain = dao.chain(owner, localId)
        val tail = chain.lastOrNull()
        if (chain.firstOrNull()?.isBlocked == true) throw LedgerFailure("Resolve the saved change first.")
        if (tail != null && posting.version != payload(tail).version + 1) {
            throw LedgerFailure("A newer local edit was saved. Reopen it before editing.")
        }
        val serverId = if (tail != null) tail.serverId else acknowledged?.serverId ?: posting.id
        val original = tail?.let { payload(it).original } ?: posting.toWire(owner)
        dao.insert(record(owner, localId, newKey(), serverId, QueuedDraft(posting.version, draft, original)))
    }

    suspend fun retry(owner: String, change: LocalTransactionChange) = database.withTransaction {
        val head = blockedHead(owner, change)
        if (head.state != TransactionSyncState.FAILED.name) throw LedgerFailure("Review the conflict before retrying.")
        mark(head, TransactionSyncState.PENDING)
    }

    suspend fun replace(owner: String, change: LocalTransactionChange, draft: WireDraft, version: Int?) =
        database.withTransaction {
            val head = blockedHead(owner, change)
            val previous = payload(head)
            val reviewedVersion = version ?: previous.version
            if (head.state == TransactionSyncState.CONFLICT.name && (version == null || head.serverId == null)) {
                throw LedgerFailure("Review the current server transaction before applying the draft.")
            }
            val replacement = record(
                owner, head.localId, newKey(), head.serverId, previous.copy(version = reviewedVersion, draft = draft),
            ).copy(sequence = head.sequence)
            dao.removeChain(owner, head.localId)
            dao.insert(replacement)
        }

    suspend fun discard(owner: String, change: LocalTransactionChange) = database.withTransaction {
        blockedHead(owner, change)
        dao.removeChain(owner, change.posting.id)
    }

    override suspend fun next(owner: String) = dao.next(owner)

    override fun payload(mutation: TransactionMutation): QueuedDraft = Json.decodeFromString(
        cipher.decrypt(mutation.owner, "mutation:${mutation.mutationId}", mutation.ciphertext),
    )

    override suspend fun mark(mutation: TransactionMutation, state: TransactionSyncState, code: String?) {
        dao.setState(mutation.owner, mutation.mutationId, state.name, code)
    }

    override suspend fun acknowledge(mutation: TransactionMutation, result: WirePosting) = database.withTransaction {
        result.forOwner(mutation.owner)
        val id = mutation.localId
        val previous = dao.acknowledgement(mutation.owner, id)
        if (previous == null || decodeAcknowledgement(previous).version < result.version) {
            saveAcknowledgement(mutation.owner, id, result)
        }
        dao.bindServerId(mutation.owner, id, result.id)
        dao.remove(mutation.owner, mutation.mutationId)
    }

    /** Preserve local ID mapping while preventing an older queued write from reviving a void. */
    suspend fun rememberVoid(owner: String, result: WirePosting) = database.withTransaction {
        result.forOwner(owner)
        val previous = dao.acknowledgement(owner, result.id) ?: return@withTransaction
        if (decodeAcknowledgement(previous).version <= result.version) {
            saveAcknowledgement(owner, previous.localId, result)
        }
    }

    private suspend fun saveAcknowledgement(owner: String, id: String, result: WirePosting) {
        val data = Json.encodeToString(WirePosting.serializer(), result).encodeToByteArray()
        dao.acknowledge(TransactionAcknowledgement(
            owner, id, result.id, cipher.encrypt(owner, "ack:$id", data),
        ))
    }

    private suspend fun blockedHead(owner: String, change: LocalTransactionChange): TransactionMutation {
        val chain = dao.chain(owner, change.posting.id)
        val head = chain.firstOrNull()
        if (head == null || head.mutationId != change.headKey || !head.isBlocked || chain.size != change.queuedCount) {
            throw LedgerFailure("The saved changes changed. Reopen them before continuing.")
        }
        return head
    }

    private val TransactionMutation.isBlocked: Boolean
        get() = state == TransactionSyncState.FAILED.name || state == TransactionSyncState.CONFLICT.name

    private fun record(owner: String, localId: String, key: String, serverId: String?, draft: QueuedDraft): TransactionMutation {
        val data = Json.encodeToString(QueuedDraft.serializer(), draft).encodeToByteArray()
        return TransactionMutation(
            owner = owner, localId = localId, mutationId = key, serverId = serverId,
            state = TransactionSyncState.PENDING.name, ciphertext = cipher.encrypt(owner, "mutation:$key", data),
        )
    }

    private fun decodeAcknowledgement(row: TransactionAcknowledgement): WirePosting =
        Json.decodeFromString(cipher.decrypt(row.owner, "ack:${row.localId}", row.ciphertext))

    private fun newKey() = UUID.randomUUID().toString()
}
