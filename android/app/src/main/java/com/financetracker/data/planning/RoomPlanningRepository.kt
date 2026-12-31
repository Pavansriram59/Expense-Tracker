package com.financetracker.data.planning

import com.financetracker.data.local.AccountCipher
import com.financetracker.data.accounts.AccountApi
import com.financetracker.data.local.CachedLedgerPage
import com.financetracker.data.local.FinanceDatabase
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.accounts.SessionExpired
import com.financetracker.domain.planning.PlanningChange
import com.financetracker.domain.planning.PlanningFailure
import com.financetracker.domain.planning.PlanningQuery
import com.financetracker.domain.planning.PlanningRepository
import com.financetracker.domain.planning.PlanningSnapshot
import com.financetracker.domain.planning.RecurringOption
import com.financetracker.domain.transactions.formatTransactionDate
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.HttpException
import retrofit2.Retrofit

/** Store only authenticated, backend-derived projections in the existing owner-scoped Room cache. */
internal class RoomPlanningRepository @Inject constructor(
    retrofit: Retrofit, database: FinanceDatabase, private val cipher: AccountCipher,
    private val reminders: BillNotifications,
) : PlanningRepository {
    private val api = retrofit.create(PlanningApi::class.java)
    private val recurring = retrofit.create(RecurringApi::class.java)
    private val accounts = retrofit.create(AccountApi::class.java)
    private val dao = database.cachedLedger()

    override suspend fun cached(owner: String, query: PlanningQuery): PlanningSnapshot? = withContext(Dispatchers.IO) {
        dao.observe(owner, query.key).first()?.let { entry ->
            runCatching {
                Json.decodeFromString<PlanningSnapshot>(cipher.decrypt(owner, query.key, entry.ciphertext))
            }.getOrNull()
        }
    }

    override suspend fun refresh(session: AccountSession, query: PlanningQuery): PlanningSnapshot = withContext(Dispatchers.IO) {
        val snapshot = authenticated { load("Bearer ${session.accessToken}", query) }
        val payload = Json.encodeToString(PlanningSnapshot.serializer(), snapshot).encodeToByteArray()
        dao.upsert(CachedLedgerPage(session.owner, query.key, cipher.encrypt(session.owner, query.key, payload)))
        if (snapshot is PlanningSnapshot.Recurring) reminders.synchronize(snapshot.workspace.upcoming)
        snapshot
    }

    private suspend fun load(token: String, query: PlanningQuery): PlanningSnapshot = when (query) {
        is PlanningQuery.Budgets -> coroutineScope {
            val budgets = async { api.budgets(token, query.month) }
            val categories = async { api.categories(token) }
            PlanningSnapshot.Budgets(budgets.await(), categories.await().filter { it.direction == "EXPENSE" }.map { it.name })
        }
        is PlanningQuery.Dashboard -> api.dashboard(token, query.month)
        is PlanningQuery.Report -> api.report(token, query.start, query.end)
        PlanningQuery.Goals -> PlanningSnapshot.Goals(api.goals(token))
        PlanningQuery.Recurring -> coroutineScope {
            val positions = async { accounts.list(token) }
            val workspace = recurring.sync(token)
            PlanningSnapshot.Recurring(workspace, positions.await().filter { it.archivedAt == null }
                .map { RecurringOption(it.id, "${it.name} · ${it.currency}") })
        }
        is PlanningQuery.RecurringHistory -> PlanningSnapshot.RecurringHistory(recurring.history(token, query.id, query.offset))
        is PlanningQuery.RecurringMatches -> PlanningSnapshot.RecurringMatches(recurring.matches(token, query.id).map {
            RecurringOption(it.id, "${it.description ?: "Transaction"} · ${formatTransactionDate(it.date)}")
        })
        is PlanningQuery.History -> PlanningSnapshot.History(api.history(token, query.goalId))
    }

    override suspend fun change(session: AccountSession, change: PlanningChange): Unit = withContext(Dispatchers.IO) {
        val token = "Bearer ${session.accessToken}"
        authenticated {
            when (change) {
                is PlanningChange.SaveBudget ->
                    if (change.id == null) api.createBudget(token, change.input) else api.updateBudget(token, change.id, change.input)
                is PlanningChange.DeleteBudget -> api.deleteBudget(token, change.id)
                is PlanningChange.SaveGoal ->
                    if (change.id == null) api.createGoal(token, change.input) else api.updateGoal(token, change.id, change.input)
                is PlanningChange.DeleteGoal -> api.deleteGoal(token, change.id)
                is PlanningChange.Contribute -> api.contribute(token, change.id, change.key, ContributionInput(change.amount))
                is PlanningChange.SaveRule ->
                    if (change.id == null) recurring.create(token, change.input) else recurring.edit(token, change.id, change.input)
                is PlanningChange.RuleStatus -> recurring.state(token, change.id, RuleState(change.status, change.version))
                is PlanningChange.ConfirmPayment -> recurring.confirm(token, change.id, change.key,
                    PaymentConfirmation(change.date, change.posting)).also { payment ->
                    payment.error?.let { throw PlanningFailure(it) }
                }
                is PlanningChange.DismissReminder -> recurring.dismiss(token, change.id)
                is PlanningChange.SaveReminders -> recurring.preferences(token, change.preferences)
            }
        }
        Unit
    }

    private suspend fun <T> authenticated(call: suspend () -> T): T = try {
        call()
    } catch (error: HttpException) {
        if (error.code() == 401 || error.code() == 403) throw SessionExpired()
        if (error.code() in 400..499) {
            val message = error.response()?.errorBody()?.use { body ->
                runCatching {
                    val data = Json.parseToJsonElement(body.string()).jsonObject
                    data["errors"]?.jsonArray?.firstOrNull()?.jsonObject?.get("message")?.jsonPrimitive?.content
                        ?: data["detail"]?.jsonPrimitive?.content
                }.getOrNull()
            }
            throw PlanningFailure(message ?: "Check the values and try again.")
        }
        if (error.code() >= 500) {
            throw PlanningFailure("Server error (HTTP ${error.code()}). Please try again shortly.")
        }
        throw error
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface PlanningRepositoryModule {
    @Binds
    @Singleton
    fun bind(repository: RoomPlanningRepository): PlanningRepository
}
