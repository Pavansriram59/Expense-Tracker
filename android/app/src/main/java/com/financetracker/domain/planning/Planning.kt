package com.financetracker.domain.planning

import com.financetracker.domain.accounts.AccountSession
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A keyed projection that can be read from the encrypted cache without a network connection. */
internal sealed interface PlanningQuery {
    val key: String

    data class Dashboard(val month: String) : PlanningQuery { override val key = "planning:dashboard:$month" }
    data class Budgets(val month: String) : PlanningQuery { override val key = "planning:budgets:$month" }
    data object Goals : PlanningQuery { override val key = "planning:goals" }
    data object Recurring : PlanningQuery { override val key = "planning:recurring" }
    data class RecurringHistory(val id: String, val offset: Int) : PlanningQuery {
        override val key = "planning:recurring-history:$id:$offset"
    }
    data class RecurringMatches(val id: String) : PlanningQuery {
        override val key = "planning:recurring-matches:$id"
    }
    data class History(val goalId: String) : PlanningQuery { override val key = "planning:history:$goalId" }
    data class Report(val start: String?, val end: String?) : PlanningQuery {
        override val key = "planning:report:${start.orEmpty()}:${end.orEmpty()}"
    }
}

/** Read-only backend projections, shared with the encrypted snapshot cache. */
@Serializable
internal sealed interface PlanningSnapshot {
    @Serializable data class Budgets(val items: List<Budget>, val categories: List<String>) : PlanningSnapshot
    @Serializable data class Goals(val items: List<Goal>) : PlanningSnapshot
    @Serializable data class History(val items: List<Contribution>) : PlanningSnapshot
    @Serializable data class Recurring(val workspace: RecurringWorkspace, val accounts: List<RecurringOption>) : PlanningSnapshot
    @Serializable data class RecurringHistory(val items: List<RecurringPayment>) : PlanningSnapshot
    @Serializable data class RecurringMatches(val items: List<RecurringOption>) : PlanningSnapshot

    @Serializable
    data class Dashboard(
        val month: String, val currency: String, val income: String, val expenses: String, val savings: String,
        @SerialName("total_balance") val balance: String,
    ) : PlanningSnapshot

    @Serializable
    data class Report(
        val currency: String, val income: String, val expenses: String, val savings: String,
        @SerialName("date_from") val start: String,
        @SerialName("date_to") val end: String,
        val categories: List<CategoryTotal>, val trend: List<MonthTotal>, val budgets: List<Budget>, val goals: List<Goal>,
    ) : PlanningSnapshot
}

@Serializable
internal data class Budget(
    val id: String, val month: String, val category: String, val currency: String,
    @SerialName("limit_amount") val limit: String,
    @SerialName("threshold_percent") val threshold: Int?,
    val spent: String, val remaining: String,
    @SerialName("overspent_amount") val overage: String,
    @SerialName("utilization_percent") val utilization: String,
    @SerialName("threshold_reached") val thresholdReached: Boolean,
    val overspent: Boolean,
    @SerialName("is_standing") val isStanding: Boolean = false,
    @SerialName("is_total") val isTotal: Boolean = false,
)

@Serializable
internal data class Goal(
    val id: String, val name: String, val currency: String,
    @SerialName("target_amount") val target: String,
    @SerialName("target_date") val targetDate: String?,
    val contributed: String, val remaining: String,
    @SerialName("progress_percent") val progress: String,
    val completed: Boolean,
)

@Serializable
internal data class Contribution(val id: String, val amount: String, @SerialName("created_at") val createdAt: String)

@Serializable
internal data class CategoryTotal(val name: String, val amount: String)

@Serializable
internal data class MonthTotal(val month: String, val income: String, val expenses: String)

@Serializable
internal data class BudgetInput(
    val month: String, val category: String,
    @SerialName("limit_amount") val amount: String,
    @SerialName("threshold_percent") val threshold: Int?,
    @SerialName("is_standing") val isStanding: Boolean = false,
    @SerialName("is_total") val isTotal: Boolean = false,
)

@Serializable
internal data class GoalInput(
    val name: String,
    @SerialName("target_amount") val target: String,
    @SerialName("target_date") val targetDate: String?,
)

internal sealed interface PlanningChange {
    data class SaveBudget(val id: String?, val input: BudgetInput) : PlanningChange
    data class DeleteBudget(val id: String) : PlanningChange
    data class SaveGoal(val id: String?, val input: GoalInput) : PlanningChange
    data class DeleteGoal(val id: String) : PlanningChange
    data class Contribute(val id: String, val amount: String, val key: String) : PlanningChange
    data class SaveRule(val id: String?, val input: RecurringRuleInput) : PlanningChange
    data class RuleStatus(val id: String, val status: String, val version: Int) : PlanningChange
    data class ConfirmPayment(val id: String, val key: String, val date: String?, val posting: String?) : PlanningChange
    data class DismissReminder(val id: String) : PlanningChange
    data class SaveReminders(val preferences: ReminderPreferences) : PlanningChange
}

internal class PlanningFailure(message: String) : Exception(message)

/** Read cached projections and send edits to the authenticated finance service. */
internal interface PlanningRepository {
    suspend fun cached(owner: String, query: PlanningQuery): PlanningSnapshot?
    suspend fun refresh(session: AccountSession, query: PlanningQuery): PlanningSnapshot
    suspend fun change(session: AccountSession, change: PlanningChange)
}
