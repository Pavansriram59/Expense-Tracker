package com.financetracker.presentation.planning

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.financetracker.domain.planning.Budget
import com.financetracker.domain.planning.BudgetInput
import com.financetracker.domain.planning.PlanningChange
import com.financetracker.domain.planning.PlanningQuery
import com.financetracker.domain.planning.PlanningSnapshot
import com.financetracker.presentation.components.FinanceButton
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceProgress
import com.financetracker.presentation.components.FinanceTextField
import com.financetracker.presentation.components.formatCurrencyAmount
import com.financetracker.presentation.screens.FinanceScreen
import com.financetracker.presentation.theme.financeColors
import com.financetracker.R

/** Manage monthly budgets without recomputing spending from local transactions. */
@Composable
internal fun BudgetsRoute(viewModel: PlanningViewModel, onAccounts: () -> Unit, onGoals: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var month by rememberSaveable { mutableStateOf(currentMonth()) }
    var filter by rememberSaveable { mutableStateOf(month) }
    var edit by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Budget?>(null) }
    var deleting by remember { mutableStateOf<Budget?>(null) }
    val query = PlanningQuery.Budgets(month)
    LaunchedEffect(query) {
        if (state.query != query || !state.loading) viewModel.load(query)
    }
    val content = state.snapshot.takeIf { state.query == query } as? PlanningSnapshot.Budgets

    FinanceScreen(R.string.budgets) {
        PlanningStatus(state, { viewModel.load(query) }, onAccounts)
        if (state.signedIn) {
            FinanceTextField(filter, { filter = it }, stringResource(R.string.planning_month))
            OutlinedButton(onClick = { if (month == filter) viewModel.load(query) else month = filter },
                enabled = validBudgetMonth(filter)) { Text(stringResource(R.string.planning_apply_month)) }
            FlowRow {
                FinanceButton(stringResource(R.string.planning_create_budget)) {
                    viewModel.clearWriteFeedback()
                    selected = null
                    edit = true
                }
                TextButton(onClick = onGoals) { Text(stringResource(R.string.planning_goals)) }
            }
            if (content?.items?.isEmpty() == true) PlanningEmpty(stringResource(R.string.budgets_empty))
            content?.items?.forEach { row ->
                BudgetCard(row, onEdit = {
                    viewModel.clearWriteFeedback()
                    selected = row
                    edit = true
                }, onDelete = {
                    viewModel.clearWriteFeedback()
                    deleting = row
                })
            }
        }
    }
    if (edit && state.signedIn) {
        BudgetEditor(selected, month, content?.categories.orEmpty(), state, { edit = false }) { input ->
            viewModel.change(PlanningChange.SaveBudget(selected?.id, input), PlanningQuery.Budgets(input.month)) {
                edit = false
                month = input.month
                filter = input.month
            }
        }
    }
    deleting?.takeIf { state.signedIn }?.let { row ->
        PlanningEditor(stringResource(R.string.planning_delete_budget), state, { deleting = null },
            onSave = { viewModel.change(PlanningChange.DeleteBudget(row.id), query) { deleting = null } },
            action = stringResource(R.string.planning_delete)) {
            Text(stringResource(R.string.planning_ledger_unchanged))
        }
    }
}

@Composable
private fun BudgetCard(row: Budget, onEdit: () -> Unit, onDelete: () -> Unit) {
    FinanceCard {
        BudgetProgress(row)
        FlowRow {
            TextButton(onClick = onEdit) { Text(stringResource(R.string.planning_edit)) }
            TextButton(onClick = onDelete) { Text(stringResource(R.string.planning_delete)) }
        }
    }
}

@Composable
internal fun BudgetProgress(row: Budget) {
    val accent = when {
        row.overspent -> financeColors.expense
        row.thresholdReached -> financeColors.warning
        else -> financeColors.savings
    }
    Text(row.category, style = MaterialTheme.typography.titleMedium)
    Text(stringResource(
        R.string.planning_budget_used,
        formatCurrencyAmount(row.currency, row.spent),
        formatCurrencyAmount(row.currency, row.limit),
        row.utilization,
    ))
    FinanceProgress(chartFraction(row.utilization, 100.0), accent)
    val remaining = if (row.overspent) R.string.planning_over_budget else R.string.planning_remaining
    Text(stringResource(remaining, formatCurrencyAmount(row.currency, if (row.overspent) row.overage else row.remaining)), color = accent)
    row.threshold?.let { threshold ->
        Text(
            stringResource(if (row.thresholdReached) R.string.planning_alert_reached else R.string.planning_alert_at, threshold),
            color = if (row.thresholdReached) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun BudgetEditor(
    budget: Budget?, currentMonth: String, categories: List<String>, state: PlanningState,
    onDismiss: () -> Unit, onSave: (BudgetInput) -> Unit,
) {
    var month by rememberSaveable { mutableStateOf(budget?.month ?: currentMonth) }
    var category by rememberSaveable { mutableStateOf(budget?.category.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(budget?.limit.orEmpty()) }
    var threshold by rememberSaveable { mutableStateOf(if (budget == null) "80" else budget.threshold?.toString().orEmpty()) }
    var validation by remember { mutableStateOf<String?>(null) }
    val invalid = stringResource(R.string.planning_budget_validation)
    PlanningEditor(stringResource(if (budget == null) R.string.planning_create_budget else R.string.planning_edit_budget),
        state, onDismiss, validation = validation, onSave = {
            val warning = threshold.trim().toIntOrNull()
            if (!validBudgetMonth(month) || category.isBlank() || amount.isBlank() ||
                (threshold.isNotBlank() && (warning == null || warning !in 1..100))) validation = invalid
            else {
                validation = null
                onSave(BudgetInput(month, category.trim(), amount.trim(), warning))
            }
        }) {
        FinanceTextField(month, { month = it }, stringResource(R.string.planning_month))
        BudgetCategory(category, { category = it }, categories)
        FinanceTextField(amount, { amount = it }, stringResource(R.string.planning_limit))
        FinanceTextField(threshold, { threshold = it }, stringResource(R.string.planning_threshold))
    }
}

@Composable
private fun BudgetCategory(category: String, pick: (String) -> Unit, categories: List<String>) {
    var expanded by remember { mutableStateOf(false) }
    FinanceTextField(category, pick, stringResource(R.string.planning_category))
    if (categories.isNotEmpty()) {
        TextButton(onClick = { expanded = true }) { Text(stringResource(R.string.planning_choose_category)) }
        DropdownMenu(expanded, { expanded = false }) {
            categories.forEach { label ->
                DropdownMenuItem(text = { Text(label) }, onClick = { pick(label); expanded = false })
            }
        }
    }
}

internal fun validBudgetMonth(month: String): Boolean =
    Regex("[0-9]{4}-(0[1-9]|1[0-2])").matches(month) && month.take(4).toInt() in 1900..9998
