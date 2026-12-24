package com.financetracker.presentation.planning

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.R
import com.financetracker.domain.planning.PlanningQuery
import com.financetracker.domain.planning.PlanningSnapshot
import com.financetracker.presentation.components.FinanceButton
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceTextField
import com.financetracker.presentation.screens.DashboardScreen
import com.financetracker.presentation.screens.FinanceScreen
import java.time.LocalDate

/** Add server-backed balances and monthly flows to the existing dashboard shell. */
@Composable
internal fun PlanningDashboardRoute(
    viewModel: PlanningViewModel, onPending: () -> Unit, onSplits: () -> Unit,
    onAccounts: () -> Unit, onAnalytics: () -> Unit, onRecurring: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var month by rememberSaveable { mutableStateOf(currentMonth()) }
    var filter by rememberSaveable { mutableStateOf(month) }
    val query = PlanningQuery.Dashboard(month)
    LaunchedEffect(query) { viewModel.load(query) }
    val dashboard = state.snapshot.takeIf { state.query == query } as? PlanningSnapshot.Dashboard
    DashboardScreen(onPending, onSplits = onSplits, liveBalance = dashboard?.let { "${it.currency} ${it.balance}" }) {
        PlanningStatus(state, { viewModel.load(query) }, onAccounts)
        if (state.signedIn) {
            FinanceTextField(filter, { filter = it }, stringResource(R.string.planning_month))
            if (validBudgetMonth(filter)) FinanceButton(stringResource(R.string.planning_apply_month)) { month = filter }
            if (dashboard != null) SummaryCard(dashboard.currency, dashboard.income, dashboard.expenses, dashboard.savings)
            FinanceButton(stringResource(R.string.planning_analytics), onAnalytics)
            FinanceButton(stringResource(R.string.recurring_title), onRecurring)
        }
    }
}

/** Show the backend's trend, category breakdown and budget/goal comparisons. */
@Composable
internal fun AnalyticsRoute(viewModel: PlanningViewModel, onAccounts: () -> Unit, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var start by rememberSaveable { mutableStateOf("") }
    var end by rememberSaveable { mutableStateOf("") }
    var selectedStart by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedEnd by rememberSaveable { mutableStateOf<String?>(null) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    val query = PlanningQuery.Report(selectedStart, selectedEnd)
    LaunchedEffect(query) { viewModel.load(query) }
    val report = state.snapshot.takeIf { state.query == query } as? PlanningSnapshot.Report
    LaunchedEffect(report) {
        if (report != null && start.isBlank() && end.isBlank()) { start = report.start; end = report.end }
    }
    FinanceScreen(R.string.planning_analytics, onBack) {
        PlanningStatus(state, { viewModel.load(query) }, onAccounts)
        if (state.signedIn) {
            FinanceTextField(start, { start = it }, stringResource(R.string.planning_start_date))
            FinanceTextField(end, { end = it }, stringResource(R.string.planning_end_date))
            FinanceButton(stringResource(R.string.planning_apply_dates)) {
                invalid = !validDateRange(start, end)
                if (!invalid) {
                    selectedStart = start
                    selectedEnd = end
                }
            }
            if (invalid) Text(stringResource(R.string.planning_invalid_dates), color = MaterialTheme.colorScheme.error)
        }
        if (report != null) ReportCards(report)
    }
}

internal fun validDateRange(start: String, end: String): Boolean {
    val from = runCatching { LocalDate.parse(start) }.getOrNull()
    val to = runCatching { LocalDate.parse(end) }.getOrNull()
    return from != null && to != null && from.year in 1900..9998 && to.year in 1900..9998 &&
        !to.isBefore(from) && (to.year - from.year) * 12 + to.monthValue - from.monthValue < 24
}

@Composable
private fun SummaryCard(currency: String, income: String, expenses: String, savings: String) {
    FinanceCard {
        Text(stringResource(R.string.planning_income, currency, income))
        Text(stringResource(R.string.planning_expenses, currency, expenses))
        Text(stringResource(R.string.planning_savings, currency, savings))
    }
}

@Composable
private fun ReportCards(report: PlanningSnapshot.Report) {
    Text(stringResource(R.string.planning_range, report.start, report.end))
    SummaryCard(report.currency, report.income, report.expenses, report.savings)
    FinanceCard {
        Text(stringResource(R.string.planning_trend), style = MaterialTheme.typography.titleMedium)
        report.trend.forEach { row ->
            Text(stringResource(R.string.planning_month_comparison, row.month, report.currency, row.income, row.expenses))
        }
    }
    FinanceCard {
        Text(stringResource(R.string.planning_spending_categories), style = MaterialTheme.typography.titleMedium)
        if (report.categories.isEmpty()) Text(stringResource(R.string.planning_no_category_spending))
        report.categories.forEach { row ->
            Text(stringResource(R.string.planning_category_total, row.name, report.currency, row.amount))
        }
    }
    FinanceCard {
        Text(stringResource(R.string.planning_budget_comparison), style = MaterialTheme.typography.titleMedium)
        if (report.budgets.isEmpty()) Text(stringResource(R.string.budgets_empty))
        report.budgets.forEach { row ->
            Text(stringResource(R.string.planning_budget_comparison_line, row.month, row.category,
                report.currency, row.spent, row.limit))
        }
    }
    FinanceCard {
        Text(stringResource(R.string.planning_goals), style = MaterialTheme.typography.titleMedium)
        if (report.goals.isEmpty()) Text(stringResource(R.string.planning_goals_empty))
        report.goals.forEach { goal ->
            Text(stringResource(R.string.planning_goal_comparison, goal.name, report.currency, goal.contributed, goal.target))
        }
    }
}
