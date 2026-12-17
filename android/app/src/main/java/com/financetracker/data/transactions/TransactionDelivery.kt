package com.financetracker.data.transactions

import com.financetracker.data.local.TransactionMutation
import com.financetracker.domain.transactions.TransactionSyncState
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.HttpException

internal interface TransactionDeliveryQueue {
    suspend fun next(owner: String): TransactionMutation?
    fun payload(mutation: TransactionMutation): QueuedDraft
    suspend fun mark(mutation: TransactionMutation, state: TransactionSyncState, code: String? = null)
    suspend fun acknowledge(mutation: TransactionMutation, result: WirePosting)
}

internal enum class DeliveryResult { DRAINED, RETRY, AUTH_REQUIRED, PAUSED }

/** Send queue heads in order; a terminal rejection only blocks its own dependent edits. */
internal suspend fun deliverTransactions(
    owner: String,
    queue: TransactionDeliveryQueue,
    active: () -> Boolean,
    send: suspend (TransactionMutation, QueuedDraft) -> WirePosting,
): DeliveryResult {
    while (active()) {
        val mutation = queue.next(owner) ?: return DeliveryResult.DRAINED
        val result = deliverHead(queue, mutation, active, send)
        if (result != null) return result
    }
    return DeliveryResult.PAUSED
}

private suspend fun deliverHead(
    queue: TransactionDeliveryQueue,
    mutation: TransactionMutation,
    active: () -> Boolean,
    send: suspend (TransactionMutation, QueuedDraft) -> WirePosting,
): DeliveryResult? {
    val payload = try {
        queue.payload(mutation)
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        queue.mark(mutation, TransactionSyncState.FAILED, "UNREADABLE_LOCAL_DRAFT")
        return null
    }
    if (!active()) return DeliveryResult.PAUSED
    try {
        queue.mark(mutation, TransactionSyncState.SYNCHRONIZING)
        if (!active()) {
            queue.mark(mutation, TransactionSyncState.PENDING)
            return DeliveryResult.PAUSED
        }
        val result = send(mutation, payload)
        check(result.owner == mutation.owner && (mutation.serverId == null || mutation.serverId == result.id))
        check(if (payload.version == 0) result.version >= 1 else result.version == payload.version + 1)
        queue.acknowledge(mutation, result)
    } catch (error: CancellationException) {
        withContext(NonCancellable) { queue.mark(mutation, TransactionSyncState.PENDING) }
        throw error
    } catch (error: HttpException) {
        return handleHttpFailure(queue, mutation, error)
    } catch (_: IOException) {
        queue.mark(mutation, TransactionSyncState.PENDING)
        return DeliveryResult.RETRY
    } catch (_: SerializationException) {
        queue.mark(mutation, TransactionSyncState.PENDING)
        return DeliveryResult.RETRY
    } catch (_: IllegalStateException) {
        // An unexpected acknowledgement may follow a committed write. Never change its key.
        queue.mark(mutation, TransactionSyncState.PENDING)
        return DeliveryResult.RETRY
    }
    return null
}

/** Extract only the API's bounded, non-sensitive machine code, not its body or detail. */
internal fun HttpException.ledgerCode(): String? = runCatching {
    response()?.errorBody()?.use { body ->
        Json.parseToJsonElement(body.string()).jsonObject["code"]?.jsonPrimitive?.content
            ?.takeIf { it.matches(Regex("[A-Z_]{3,64}")) }
    }
}.getOrNull()

private suspend fun handleHttpFailure(
    queue: TransactionDeliveryQueue, mutation: TransactionMutation, error: HttpException,
): DeliveryResult? {
    val status = error.code()
    if (status == 401 || status == 403) {
        queue.mark(mutation, TransactionSyncState.PENDING)
        return DeliveryResult.AUTH_REQUIRED
    }
    if (status == 408 || status == 429 || status >= 500) {
        queue.mark(mutation, TransactionSyncState.PENDING)
        return DeliveryResult.RETRY
    }
    val code = error.ledgerCode()
    val conflict = code in setOf("VERSION_CONFLICT", "NOT_EDITABLE", "TRANSACTION_NOT_FOUND", "IDEMPOTENCY_CONFLICT")
    queue.mark(mutation, if (conflict) TransactionSyncState.CONFLICT else TransactionSyncState.FAILED, code ?: "REJECTED")
    return null
}
