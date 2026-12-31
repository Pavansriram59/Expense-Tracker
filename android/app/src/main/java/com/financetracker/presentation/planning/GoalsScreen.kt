package com.financetracker.presentation.planning

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.domain.planning.Goal
import com.financetracker.domain.planning.GoalInput
import com.financetracker.domain.planning.PlanningChange
import com.financetracker.domain.planning.PlanningQuery
import com.financetracker.domain.planning.PlanningSnapshot
import com.financetracker.domain.transactions.formatTransactionDate
import com.financetracker.presentation.components.FinanceBadge
import com.financetracker.presentation.components.FinanceButton
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceDateField
import com.financetracker.presentation.components.FinanceProgress
import com.financetracker.presentation.components.FinanceTextField
import com.financetracker.presentation.components.currencySymbol
import com.financetracker.presentation.components.formatCurrencyAmount
import com.financetracker.presentation.screens.FinanceScreen
import com.financetracker.presentation.theme.financeColors
import com.financetracker.R
import java.util.UUID

/** Display and manage the user's virtual savings allocations. */
@Composable
internal fun GoalsRoute(
    viewModel: PlanningViewModel, onAccounts: () -> Unit, onBack: () -> Unit, onHistory: (Goal) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val query = PlanningQuery.Goals
    LaunchedEffect(query) { viewModel.load(query) }
    val rows = (state.snapshot.takeIf { state.query == query } as? PlanningSnapshot.Goals)?.items
    var editing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Goal?>(null) }
    var depositing by remember { mutableStateOf<Goal?>(null) }
    var deleting by remember { mutableStateOf<Goal?>(null) }
    FinanceScreen(R.string.planning_goals, onBack) {
        PlanningStatus(state, { viewModel.load(query) }, onAccounts)
        if (state.signedIn) {
            FinanceButton(stringResource(R.string.planning_create_goal)) {
                viewModel.clearWriteFeedback()
                selected = null
                editing = true
            }
            if (rows?.isEmpty() == true) PlanningEmpty(stringResource(R.string.planning_goals_empty))
            rows?.forEach { goal ->
                GoalCard(goal, { onHistory(goal) }, onEdit = {
                    viewModel.clearWriteFeedback()
                    selected = goal
                    editing = true
                }, onContribute = {
                    viewModel.clearWriteFeedback()
                    depositing = goal
                }, onDelete = {
                    viewModel.clearWriteFeedback()
                    deleting = goal
                })
            }
        }
    }
    if (editing && state.signedIn) {
        GoalEditor(selected, state, { editing = false }) { input ->
            viewModel.change(PlanningChange.SaveGoal(selected?.id, input), query) { editing = false }
        }
    }
    depositing?.takeIf { state.signedIn }?.let { goal ->
        ContributionEditor(goal, state, { depositing = null }) { change ->
            viewModel.change(change, query) { depositing = null }
        }
    }
    deleting?.takeIf { state.signedIn }?.let { goal ->
        PlanningEditor(stringResource(R.string.planning_delete_goal), state, { deleting = null },
            onSave = { viewModel.change(PlanningChange.DeleteGoal(goal.id), query) { deleting = null } },
            action = stringResource(R.string.planning_delete)) {
            Text(stringResource(R.string.planning_delete_goal_hint))
        }
    }
}

@Composable
private fun GoalCard(goal: Goal, onHistory: () -> Unit, onEdit: () -> Unit, onContribute: () -> Unit, onDelete: () -> Unit) {
    FinanceCard {
        Text(goal.name, style = MaterialTheme.typography.titleMedium)
        goal.targetDate?.let { Text(stringResource(R.string.planning_due_date, it)) }
        Text(stringResource(
            R.string.planning_goal_progress,
            formatCurrencyAmount(goal.currency, goal.contributed),
            formatCurrencyAmount(goal.currency, goal.target),
            goal.progress,
        ))
        FinanceProgress(chartFraction(goal.progress, 100.0), financeColors.savings)
        if (goal.completed) FinanceBadge(stringResource(R.string.planning_goal_complete), financeColors.income)
        else Text(stringResource(R.string.planning_remaining, formatCurrencyAmount(goal.currency, goal.remaining)), color = financeColors.savings)
        FlowRow {
            TextButton(onClick = onContribute) { Text(stringResource(R.string.planning_contribute)) }
            TextButton(onClick = onHistory) { Text(stringResource(R.string.planning_history)) }
            TextButton(onClick = onEdit) { Text(stringResource(R.string.planning_edit)) }
            TextButton(onClick = onDelete) { Text(stringResource(R.string.planning_delete)) }
        }
    }
}

@Composable
private fun GoalEditor(goal: Goal?, state: PlanningState, onDismiss: () -> Unit, onSave: (GoalInput) -> Unit) {
    var name by rememberSaveable { mutableStateOf(goal?.name.orEmpty()) }
    var target by rememberSaveable { mutableStateOf(goal?.target.orEmpty()) }
    var date by rememberSaveable { mutableStateOf(goal?.targetDate.orEmpty()) }
    PlanningEditor(stringResource(if (goal == null) R.string.planning_create_goal else R.string.planning_edit_goal),
        state, onDismiss, onSave = { onSave(GoalInput(name.trim(), target.trim(), date.trim().ifBlank { null })) }) {
        FinanceTextField(name, { name = it }, stringResource(R.string.planning_goal_name))
        FinanceTextField(target, { target = it }, stringResource(R.string.planning_goal_target))
        FinanceDateField(
            value = date,
            label = stringResource(R.string.planning_optional_date),
            onDateSelected = { date = it.toString() },
            onClear = { date = "" },
            enabled = !state.saving,
        )
    }
}

@Composable
private fun ContributionEditor(
    goal: Goal, state: PlanningState, onDismiss: () -> Unit, onSave: (PlanningChange.Contribute) -> Unit,
) {
    var amount by rememberSaveable { mutableStateOf("") }
    val key = rememberSaveable { UUID.randomUUID().toString() }
    PlanningEditor(stringResource(R.string.planning_contribute), state, onDismiss, onSave = {
        onSave(PlanningChange.Contribute(goal.id, amount.trim(), key))
    }) {
        FinanceTextField(amount, { amount = it }, stringResource(R.string.planning_amount, currencySymbol(goal.currency)))
    }
}

/** View the recorded UTC allocations for an owned goal. */
@Composable
internal fun HistoryRoute(
    viewModel: PlanningViewModel, id: String, currency: String, onAccounts: () -> Unit, onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val query = PlanningQuery.History(id)
    LaunchedEffect(query) { viewModel.load(query) }
    val snapshot = state.snapshot.takeIf { state.query == query } as? PlanningSnapshot.History
    FinanceScreen(R.string.planning_history, onBack) {
        PlanningStatus(state, { viewModel.load(query) }, onAccounts)
        if (snapshot?.items?.isEmpty() == true) PlanningEmpty(stringResource(R.string.planning_history_empty))
        snapshot?.items?.forEach { contribution ->
            FinanceCard { Text(stringResource(R.string.planning_history_entry,
                formatTransactionDate(contribution.createdAt), formatCurrencyAmount(currency, contribution.amount))) }
        }
    }
}
