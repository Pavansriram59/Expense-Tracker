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
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.HttpException
import retrofit2.Retrofit

private const val WORKSPACE = "splits:workspace"

@Serializable
private data class WireWorkspace(
    val friends: List<WireFriend>, val bills: List<WireSplit>, val history: List<WireCash>,
    val accounts: List<AccountDto>, val expenses: List<WirePosting>, val page: Int, val more: Boolean,
) {
    fun forOwner(owner: String): SplitWorkspace {
        return SplitWorkspace(
            friends.map(WireFriend::toDomain), bills.map(WireSplit::toDomain), history.map(WireCash::toDomain),
            accounts.map { it.forOwner(owner) }.filter { it.archivedAt == null }.map {
                ReceiptAccount(it.id, it.name, it.currency)
            },
            expenses.filter { expense -> bills.none { it.transactionId == expense.id } }.map {
                it.forOwner(owner)
                Expense(it.id, it.description ?: "Posted expense", it.currency, it.amount, it.version)
            },
            page, more,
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
        row?.let { Json.decodeFromString<WireWorkspace>(cipher.decrypt(owner, WORKSPACE, it.ciphertext)).forOwner(owner) }
    }.flowOn(Dispatchers.IO)

    override suspend fun refresh(session: AccountSession, page: Int) = withContext(Dispatchers.IO) {
        val snapshot = authenticated { load(session.token, page) }
        snapshot.forOwner(session.owner)
        val payload = Json.encodeToString(WireWorkspace.serializer(), snapshot).encodeToByteArray()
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
        val bills = async { api.bills(token) }
        val history = async { api.history(token) }
        val positions = async { accounts.list(token) }
        val response = ledger.list(token, mapOf("type" to "EXPENSE", "page" to page.toString()))
        WireWorkspace(friends.await(), bills.await(), history.await(), positions.await(),
            response.items, page, response.hasMore)
    }

    override suspend fun change(session: AccountSession, change: SplitChange, key: String) {
        authenticated {
            val token = session.token
            when (change) {
                is SplitChange.Contact -> {
                    val body = FriendChange(change.name, change.archived)
                    if (change.id == null) api.addFriend(token, body) else api.editFriend(token, change.id, body)
                }
                is SplitChange.Allocation -> saveAllocation(token, change)
                is SplitChange.Receipt -> api.receive(token, key,
                    Receive(change.billId, change.friendId, change.accountId, change.amount))
                is SplitChange.Refund -> api.refund(token, change.billId, key, RefundInput(change.version, change.amount))
                is SplitChange.Reverse -> api.reverse(token, change.eventId)
            }
        }
    }

    private suspend fun saveAllocation(token: String, change: SplitChange.Allocation): WireSplit {
        val allocation = AllocationInput(change.strategy.name,
            change.members.map { (id, value) -> MemberInput(id, value) }, change.personal)
        val bill = change.bill
        return if (bill != null) api.edit(token, bill.id, EditSplit(bill.version, allocation))
        else {
            val expense = requireNotNull(change.expense)
            api.create(token, CreateSplit(expense.id, expense.version, allocation))
        }
    }

    private val AccountSession.token: String get() = "Bearer $accessToken"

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
