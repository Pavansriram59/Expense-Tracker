package com.financetracker.data.splits

import com.financetracker.data.accounts.AccountApi
import com.financetracker.data.accounts.AccountDto
import com.financetracker.data.local.AccountCipher
import com.financetracker.data.local.CachedLedgerPage
import com.financetracker.data.local.FinanceDatabase
import com.financetracker.data.transactions.LedgerApi
import com.financetracker.data.transactions.WirePosting
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.accounts.SessionExpired
import com.financetracker.domain.splits.Expense
import com.financetracker.domain.splits.ReceiptAccount
import com.financetracker.domain.splits.SplitChange
import com.financetracker.domain.splits.SplitFailure
import com.financetracker.domain.splits.SplitRepository
import com.financetracker.domain.splits.SplitWorkspace
import com.financetracker.domain.transactions.LedgerKind
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import retrofit2.HttpException
import retrofit2.Response
import retrofit2.Retrofit

private const val WORKSPACE = "splits:workspace"
private val splitJson = Json { ignoreUnknownKeys = true }

@Serializable
private data class WireWorkspace(
    val friends: List<WireFriend>,
    val bills: List<WireSplit>,
    val history: List<WireCash>,
    val accounts: List<AccountDto>,
    val expenses: List<WirePosting>,
    val page: Int,
    val more: Boolean,
    val groups: List<WireGroup> = emptyList(),
) {
    fun forOwner(owner: String): SplitWorkspace {
        return SplitWorkspace(
            friends = friends.map(WireFriend::toDomain),
            bills = bills.map(WireSplit::toDomain),
            events = history.map(WireCash::toDomain),
            accounts = accounts.map { it.forOwner(owner) }.filter { it.archivedAt == null }.map {
                ReceiptAccount(it.id, it.name, it.currency)
            },
            expenses = expenses.filter { expense -> bills.none { it.transactionId == expense.id } }.map {
                it.forOwner(owner)
                Expense(it.id, it.description ?: "Posted expense", it.currency, it.amount, it.version)
            },
            page = page,
            more = more,
            groups = groups.map(WireGroup::toDomain),
        )
    }
}

/** Stores confirmed split data in the existing owner-scoped encrypted Room cache. */
internal class RoomSplitRepository @Inject constructor(
    retrofit: Retrofit,
    database: FinanceDatabase,
    private val cipher: AccountCipher,
) : SplitRepository {
    private val api = retrofit.create(SplitApi::class.java)
    private val accounts = retrofit.create(AccountApi::class.java)
    private val ledger = retrofit.create(LedgerApi::class.java)
    private val dao = database.cachedLedger()

    override fun observe(owner: String): Flow<SplitWorkspace?> = dao.observe(owner, WORKSPACE).map { row ->
        row?.let { splitJson.decodeFromString<WireWorkspace>(cipher.decrypt(owner, WORKSPACE, it.ciphertext)).forOwner(owner) }
    }.flowOn(Dispatchers.IO)

    override suspend fun refresh(session: AccountSession, page: Int) = withContext(Dispatchers.IO) {
        val snapshot = authenticated { load(session.token, page) }
        snapshot.forOwner(session.owner)
        val payload = splitJson.encodeToString(WireWorkspace.serializer(), snapshot).encodeToByteArray()
        dao.upsert(CachedLedgerPage(session.owner, WORKSPACE, cipher.encrypt(session.owner, WORKSPACE, payload)))
    }

    override suspend fun expense(session: AccountSession, transactionId: String): Expense {
        val row = authenticated { ledger.get(session.token, transactionId) }
        val posting = row.forOwner(session.owner)
        if (posting.kind != LedgerKind.EXPENSE || posting.voided) {
            throw SplitFailure("Only an active posted expense can be shared.")
        }
        return Expense(row.id, row.description ?: "Posted expense", row.currency, row.amount, row.version)
    }

    private suspend fun load(token: String, page: Int): WireWorkspace = coroutineScope {
        val friends = async { api.friends(token) }
        val groups = async { api.groups(token) }
        val bills = async { api.bills(token) }
        val history = async { api.history(token) }
        val positions = async { accounts.list(token) }
        val response = ledger.list(token, mapOf("type" to "EXPENSE", "page" to page.toString()))
        WireWorkspace(
            friends = friends.await(),
            bills = bills.await(),
            history = history.await(),
            accounts = positions.await(),
            expenses = response.items,
            page = page,
            more = response.hasMore,
            groups = groups.await(),
        )
    }

    override suspend fun change(session: AccountSession, change: SplitChange, key: String) {
        authenticated {
            val token = session.token
            when (change) {
                is SplitChange.Contact -> {
                    val body = FriendChange(change.name, change.archived)
                    if (change.id == null) api.addFriend(token, body) else api.editFriend(token, change.id, body)
                }
                is SplitChange.DeleteFriend -> ensureSuccess(api.deleteFriend(token, change.id))
                is SplitChange.Group -> saveGroup(token, change)
                is SplitChange.DeleteGroup -> ensureSuccess(api.deleteGroup(token, change.id))
                is SplitChange.GroupMembership -> {
                    if (change.add) api.addGroupMember(token, change.groupId, GroupMemberInput(change.friendId))
                    else api.removeGroupMember(token, change.groupId, change.friendId)
                }
                is SplitChange.Allocation -> saveAllocation(token, change)
                is SplitChange.Receipt -> api.receive(token, key,
                    Receive(change.billId, change.friendId, change.accountId, change.amount))
                is SplitChange.Refund -> api.refund(token, change.billId, key, RefundInput(change.version, change.amount))
                is SplitChange.Reverse -> api.reverse(token, change.eventId)
            }
        }
    }

    private suspend fun saveGroup(token: String, change: SplitChange.Group): WireGroup {
        val id = change.id
        if (id == null) {
            return api.addGroup(
                token,
                CreateGroupInput(
                    name = requireNotNull(change.name),
                    description = change.description?.takeIf { it.isNotBlank() },
                    memberIds = change.memberIds,
                ),
            )
        }
        val body = buildJsonObject {
            put("version", requireNotNull(change.version))
            change.name?.let { put("name", it) }
            if (change.description != null) {
                val trimmed = change.description.trim()
                put("description", if (trimmed.isEmpty()) JsonNull else JsonPrimitive(trimmed))
            }
            change.archived?.let { put("archived", it) }
        }
        return api.editGroup(token, id, body)
    }

    private suspend fun saveAllocation(token: String, change: SplitChange.Allocation): WireSplit {
        val allocation = AllocationInput(change.strategy.name,
            change.members.map { (id, value) -> MemberInput(id, value) }, change.personal)
        val allocationJson = splitJson.encodeToJsonElement(allocation)
        val bill = change.bill
        return if (bill != null) {
            val body = buildJsonObject {
                put("version", bill.version)
                put("allocation", allocationJson)
                if (change.updateGroup) {
                    put("group_id", if (change.groupId == null) JsonNull else JsonPrimitive(change.groupId))
                }
            }
            api.edit(token, bill.id, body)
        } else {
            val expense = requireNotNull(change.expense)
            val body = buildJsonObject {
                put("transaction_id", expense.id)
                put("version", expense.version)
                put("allocation", allocationJson)
                if (change.groupId != null) put("group_id", change.groupId)
            }
            api.create(token, body)
        }
    }

    private val AccountSession.token: String get() = "Bearer $accessToken"

    private fun ensureSuccess(response: Response<Unit>) {
        if (response.isSuccessful) return
        if (response.code() == 401 || response.code() == 403) throw SessionExpired()
        val detail = runCatching {
            response.errorBody()?.use { Json.parseToJsonElement(it.string()).jsonObject["detail"]?.jsonPrimitive?.content }
        }.getOrNull()
        if (response.code() in 400..499 && detail != null) throw SplitFailure(detail)
        throw HttpException(response)
    }

    private suspend fun <T> authenticated(call: suspend () -> T): T = try {
        call()
    } catch (error: HttpException) {
        if (error.code() == 401 || error.code() == 403) throw SessionExpired()
        val detail = runCatching {
            error.response()?.errorBody()?.use { Json.parseToJsonElement(it.string()).jsonObject["detail"]?.jsonPrimitive?.content }
        }.getOrNull()
        if (error.code() in 400..499 && detail != null) throw SplitFailure(detail)
        throw error
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface SplitRepositoryModule {
    @Binds
    @Singleton
    fun bind(implementation: RoomSplitRepository): SplitRepository
}
