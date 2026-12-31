package com.financetracker.domain.splits

import com.financetracker.domain.accounts.AccountSession
import kotlinx.coroutines.flow.Flow

internal data class Friend(val id: String, val name: String, val archived: Boolean, val balances: Map<String, String>)
internal enum class GroupStatus { EMPTY, ACTIVE, SETTLED }
internal data class SplitGroup(
    val id: String,
    val name: String,
    val description: String?,
    val archived: Boolean,
    val version: Int,
    val memberIds: List<String>,
    val billIds: List<String>,
    val totalGross: Map<String, String>,
    val totalOutstanding: Map<String, String>,
    val status: GroupStatus,
    val settledAt: String?,
)
internal data class Expense(val id: String, val name: String, val currency: String, val amount: String, val version: Int)
internal data class Share(val friendId: String, val amount: String, val settled: String, val outstanding: String)
internal data class SplitBill(
    val id: String,
    val transactionId: String,
    val name: String,
    val currency: String,
    val gross: String,
    val refunded: String,
    val personal: String,
    val version: Int,
    val voided: Boolean,
    val shares: List<Share>,
    val groupId: String? = null,
)
internal data class ReceiptAccount(val id: String, val name: String, val currency: String)
internal data class CashEvent(
    val id: String,
    val friendId: String?,
    val kind: CashKind,
    val currency: String,
    val amount: String,
    val date: String,
    val reversesId: String?,
    val splitId: String? = null,
)
internal enum class CashKind { RECEIPT, REFUND, REVERSAL }
internal enum class SplitStrategy(val label: String) { EQUAL("Equal"), EXACT("Custom amounts"), PERCENTAGE("Percentages") }

internal data class SplitWorkspace(
    val friends: List<Friend>,
    val bills: List<SplitBill>,
    val events: List<CashEvent>,
    val accounts: List<ReceiptAccount>,
    val expenses: List<Expense>,
    val page: Int,
    val more: Boolean,
    val groups: List<SplitGroup> = emptyList(),
)

/** A request contains allocation rules, never client-calculated balances. */
internal sealed interface SplitChange {
    data class Contact(val id: String?, val name: String? = null, val archived: Boolean? = null) : SplitChange
    data class DeleteFriend(val id: String) : SplitChange
    data class Group(
        val id: String?,
        val version: Int? = null,
        val name: String? = null,
        val description: String? = null,
        val archived: Boolean? = null,
        val memberIds: List<String> = emptyList(),
    ) : SplitChange
    data class DeleteGroup(val id: String) : SplitChange
    data class GroupMembership(val groupId: String, val friendId: String, val add: Boolean) : SplitChange
    data class Allocation(
        val expense: Expense?,
        val bill: SplitBill?,
        val strategy: SplitStrategy,
        val personal: String?,
        val members: Map<String, String?>,
        val groupId: String? = null,
        val updateGroup: Boolean = false,
    ) : SplitChange
    data class Receipt(val billId: String, val friendId: String, val accountId: String, val amount: String) : SplitChange
    data class Refund(val billId: String, val version: Int, val amount: String) : SplitChange
    data class Reverse(val eventId: String) : SplitChange
}

internal class SplitFailure(message: String) : Exception(message)

internal interface SplitRepository {
    /** Observe the last server-confirmed, owner-scoped workspace from local storage. */
    fun observe(owner: String): Flow<SplitWorkspace?>

    /** Refresh contacts, payments, obligations, and cash history as one local snapshot. */
    suspend fun refresh(session: AccountSession, page: Int)

    /** Read the precise confirmed expense requested by a review handoff. */
    suspend fun expense(session: AccountSession, transactionId: String): Expense

    /** Submit an online mutation without fabricating any offline financial results. */
    suspend fun change(session: AccountSession, change: SplitChange, key: String)
}
