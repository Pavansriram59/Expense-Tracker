package com.financetracker.presentation.planning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedButton
import com.financetracker.presentation.components.FinanceSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.domain.planning.MonthTotal
import com.financetracker.domain.planning.PlanningQuery
import com.financetracker.domain.planning.PlanningSnapshot
import com.financetracker.presentation.components.FinanceAmount
import com.financetracker.presentation.components.FinanceButton
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceSection
import com.financetracker.presentation.components.FinanceTextField
import com.financetracker.presentation.screens.DashboardScreen
import com.financetracker.presentation.screens.FinanceScreen
import com.financetracker.presentation.theme.financeColors
import com.financetracker.R
import java.time.LocalDate
import java.time.YearMonth

/** Add server-backed balances and monthly flows to the existing dashboard shell. */
@Composable
internal fun PlanningDashboardRoute(
    viewModel: PlanningViewModel, onPending: () -> Unit, onSplits: () -> Unit,
    onAccounts: () -> Unit, onAnalytics: () -> Unit, onRecurring: () -> Unit,
    breakdownModel: PlanningViewModel,
    reviewPreview: @Composable () -> Unit,
) {
    val breakdownState by breakdownModel.state.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var month by rememberSaveable { mutableStateOf(currentMonth()) }
    var monthPicker by rememberSaveable { mutableStateOf(false) }
    val query = PlanningQuery.Dashboard(month)
    val selectedMonth = YearMonth.parse(month)
    val breakdownQuery = PlanningQuery.Report(selectedMonth.atDay(1).toString(), selectedMonth.atEndOfMonth().toString())
    LaunchedEffect(query) { viewModel.load(query) }
    LaunchedEffect(breakdownQuery) { breakdownModel.load(breakdownQuery) }
    val breakdown = breakdownState.snapshot.takeIf { breakdownState.query == breakdownQuery } as? PlanningSnapshot.Report
    val dashboard = state.snapshot.takeIf { state.query == query } as? PlanningSnapshot.Dashboard
    DashboardScreen(
        onPending, onSplits = onSplits, liveBalance = dashboard?.let { "${it.currency} ${it.balance}" },
        reviewPreview = reviewPreview,
        overview = {
            PlanningStatus(state, { viewModel.load(query) }, onAccounts)
            if (state.signedIn) {
                OutlinedButton(onClick = { monthPicker = true }, shape = MaterialTheme.shapes.small) {
                    Text("Reporting month: $month")
                }
                dashboard?.let { SummaryCard(it.currency, it.income, it.expenses, it.savings) }
            }
        },
    ) {
        if (state.signedIn) {
            dashboard?.let { CashFlowChart(it.currency, listOf(MonthTotal(it.month, it.income, it.expenses))) }
            FlowRow {
                TextButton(onClick = onAnalytics) { Text(stringResource(R.string.planning_analytics)) }
                TextButton(onClick = onRecurring) { Text(stringResource(R.string.recurring_title)) }
            }
            if (breakdown != null) {
                CategoryBars(breakdown.currency, breakdown.categories.take(5), title = "Top spending categories")
                FinanceSection("Budget progress")
                if (breakdown.budgets.isEmpty()) PlanningEmpty(stringResource(R.string.budgets_empty))
                breakdown.budgets.take(4).forEach { budget -> FinanceCard { BudgetProgress(budget) } }
                if (breakdown.categories.size > 5 || breakdown.budgets.size > 4) {
                    TextButton(onClick = onAnalytics) { Text("See full breakdown") }
                }
            }
            if (breakdownState.readError != null) PlanningStatus(breakdownState, { breakdownModel.load(breakdownQuery) }, onAccounts)
        }
    }
    if (monthPicker && state.signedIn) {
        var draft by rememberSaveable { mutableStateOf(month) }
        FinanceSheet("Reporting month", { monthPicker = false }, stringResource(R.string.planning_apply_month),
            enabled = validBudgetMonth(draft), onSubmit = {
                month = draft
                monthPicker = false
            }) {
            FinanceTextField(draft, { draft = it }, stringResource(R.string.planning_month))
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
            FinanceSection("Report dates")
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
        FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FinanceAmount("Income", "$currency $income", financeColors.income)
            FinanceAmount("Expenses", "$currency $expenses", financeColors.expense)
            FinanceAmount("Net savings", "$currency $savings",
                if (savings.startsWith("-")) financeColors.expense else financeColors.savings)
        }
    }
}

@Composable
private fun ReportCards(report: PlanningSnapshot.Report) {
    Text(stringResource(R.string.planning_range, report.start, report.end))
    SummaryCard(report.currency, report.income, report.expenses, report.savings)
    CashFlowChart(report.currency, report.trend)
    CategoryBars(report.currency, report.categories)
    FinanceCard {
        Text(stringResource(R.string.planning_budget_comparison), style = MaterialTheme.typography.titleMedium)
        if (report.budgets.isEmpty()) Text(stringResource(R.string.budgets_empty))
        report.budgets.forEach { row ->
            Text(row.month, style = MaterialTheme.typography.labelMedium)
            BudgetProgress(row)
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
