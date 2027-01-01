package com.financetracker.presentation.planning

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.R
import com.financetracker.domain.planning.Budget
import com.financetracker.domain.planning.Goal
import com.financetracker.domain.planning.PlanningQuery
import com.financetracker.domain.planning.PlanningSnapshot
import com.financetracker.presentation.components.BudgetsPieIcon
import com.financetracker.presentation.components.DashboardGridIcon
import com.financetracker.presentation.components.FinanceAmount
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceDateField
import com.financetracker.presentation.components.FinanceMonthPickerContent
import com.financetracker.presentation.components.FinanceSheet
import com.financetracker.presentation.components.TrendsLineIcon
import com.financetracker.presentation.components.formatCurrencyAmount
import com.financetracker.presentation.screens.ActivityAndInsightsCard
import com.financetracker.presentation.screens.DashboardScreen
import com.financetracker.presentation.screens.FinanceScreen
import com.financetracker.presentation.screens.splitDisplayAmount
import com.financetracker.presentation.theme.financeColors
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val MonthChipFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)

/** Formats a `"YYYY-MM"` key into a 3-letter month and year label such as `"Jan 2027"`. */
internal fun formatMonthChipLabel(monthKey: String): String =
    runCatching { YearMonth.parse(monthKey).format(MonthChipFormatter) }.getOrDefault(monthKey)

internal enum class InsightsTab {
    TRENDS,
    CATEGORIES,
}

internal enum class InsightsRangePreset(val months: Int?, @StringRes val labelRes: Int) {
    ONE_MONTH(1, R.string.insights_range_1m),
    THREE_MONTHS(3, R.string.insights_range_3m),
    SIX_MONTHS(6, R.string.insights_range_6m),
    ONE_YEAR(12, R.string.insights_range_1y),
    CUSTOM(null, R.string.insights_range_custom),
}

internal data class BudgetsGoalsSummary(
    val budgetCount: Int,
    val overspentBudgetCount: Int,
    val goalCount: Int,
) {
    val hasAny: Boolean get() = budgetCount > 0 || goalCount > 0
}

/** Resolves an inclusive UTC date pair for a quick range preset ending on [anchorMonth]. */
internal fun resolvePresetDateRange(
    preset: InsightsRangePreset,
    anchorMonth: YearMonth,
): Pair<String?, String?> {
    val monthSpan = preset.months ?: return null to null
    val start = anchorMonth.minusMonths((monthSpan - 1).toLong()).atDay(1)
    val end = anchorMonth.atEndOfMonth()
    return start.toString() to end.toString()
}

/** Formats an inclusive UTC range into a compact label such as "Jul–Dec 2026". */
internal fun formatInsightsRangeLabel(start: String?, end: String?): String {
    val from = start?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return ""
    val to = end?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return ""
    val fromMonth = YearMonth.from(from)
    val toMonth = YearMonth.from(to)
    val fromShort = fromMonth.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
    val toShort = toMonth.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
    return when {
        fromMonth == toMonth -> "$toShort ${toMonth.year}"
        fromMonth.year == toMonth.year -> "$fromShort–$toShort ${toMonth.year}"
        else -> "$fromShort ${fromMonth.year}–$toShort ${toMonth.year}"
    }
}

/** Combines an optional preset code ("6M") with the compact active range text. */
internal fun formatRangeChipLabel(presetLabel: String?, start: String?, end: String?): String {
    val range = formatInsightsRangeLabel(start, end)
    return when {
        !presetLabel.isNullOrBlank() && range.isNotBlank() -> "$presetLabel · $range"
        !presetLabel.isNullOrBlank() -> presetLabel
        else -> range
    }
}

/** Summarizes budget and goal counts for the Insights Budgets & goals navigation card. */
internal fun summarizeBudgetsAndGoals(
    budgets: List<Budget>,
    goals: List<Goal>,
): BudgetsGoalsSummary = BudgetsGoalsSummary(
    budgetCount = budgets.size,
    overspentBudgetCount = budgets.count { it.overspent },
    goalCount = goals.size,
)

/** Add server-backed balances, spending circle, and monthly flows to the dashboard shell. */
@Composable
internal fun PlanningDashboardRoute(
    viewModel: PlanningViewModel,
    onPending: () -> Unit,
    onSplits: () -> Unit,
    onAccounts: () -> Unit,
    onInsights: (String?) -> Unit,
    onRecurring: () -> Unit,
    breakdownModel: PlanningViewModel,
    onProfile: () -> Unit = {},
    onSearch: () -> Unit = {},
    savingsDeck: (@Composable (liveBalance: String?) -> Unit)? = null,
    creditCardsDeck: (@Composable () -> Unit)? = null,
    recentTransactions: @Composable () -> Unit = {},
    accountsPreview: @Composable () -> Unit = {},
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
    val liveBalance = dashboard?.let { formatCurrencyAmount(it.currency, it.balance) }
    val monthLabel = formatMonthChipLabel(month)
    val monthDescription = stringResource(R.string.reporting_month) + ": $monthLabel"
    DashboardScreen(
        onPending = onPending,
        onSplits = onSplits,
        onProfile = onProfile,
        onSearch = onSearch,
        liveBalance = liveBalance,
        savingsDeck = if (state.signedIn && savingsDeck != null) {
            { savingsDeck(liveBalance) }
        } else null,
        cashflowCard = if (state.signedIn && dashboard != null) {
            {
                MonthlyBudgetCard(
                    monthLabel = monthLabel,
                    monthDescription = monthDescription,
                    currency = dashboard.currency,
                    expenses = dashboard.expenses,
                    budgets = breakdown?.budgets.orEmpty(),
                    onOpenMonthPicker = { monthPicker = true },
                    onOpenInsights = { onInsights(month) },
                )
            }
        } else null,
        recentTransactions = {
            if (state.signedIn) recentTransactions()
        },
        activityInsights = {
            ActivityAndInsightsCard(
                onPending = onPending,
                onRecurring = onRecurring,
                reviewBadge = reviewPreview,
            )
        },
        creditCardsDeck = if (state.signedIn && creditCardsDeck != null) creditCardsDeck else null,
        reviewPreview = reviewPreview,
        overview = {
            PlanningStatus(state, { viewModel.load(query) }, onAccounts)
            if (state.signedIn && breakdownState.readError != null) {
                PlanningStatus(breakdownState, { breakdownModel.load(breakdownQuery) }, onAccounts)
            }
        },
    ) {
        if (state.signedIn && creditCardsDeck == null) {
            accountsPreview()
        }
    }
    if (monthPicker && state.signedIn) {
        var draft by rememberSaveable { mutableStateOf(month) }
        FinanceSheet(
            stringResource(R.string.reporting_month),
            { monthPicker = false },
            stringResource(R.string.planning_apply_month),
            enabled = validBudgetMonth(draft),
            onSubmit = {
                month = draft
                monthPicker = false
            },
        ) {
            FinanceMonthPickerContent(
                selectedMonth = draft,
                onSelect = { draft = it },
            )
        }
    }
}

/** Ultra-minimal Option 2 monthly budget card separated from the cumulative savings balance deck. */
@Composable
private fun MonthlyBudgetCard(
    monthLabel: String,
    monthDescription: String,
    currency: String,
    expenses: String,
    budgets: List<Budget>,
    onOpenMonthPicker: () -> Unit,
    onOpenInsights: () -> Unit,
) {
    val progress = computeOverallBudgetProgress(currency, expenses, budgets)
    val spentFormatted = formatCurrencyAmount(currency, expenses)
    val barColor = when {
        !progress.hasBudget -> MaterialTheme.colorScheme.outlineVariant
        progress.isOverspent -> financeColors.expense
        progress.isWarning -> financeColors.warning
        else -> financeColors.savings
    }
    val statusText = when {
        !progress.hasBudget -> stringResource(R.string.budget_no_limit)
        progress.isOverspent -> stringResource(R.string.budget_over_limit, progress.overageText)
        else -> stringResource(R.string.budget_remaining_label, progress.remainingText)
    }
    val statusColor = when {
        progress.isOverspent -> financeColors.expense
        progress.isWarning -> financeColors.warning
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val barDescription = buildString {
        append(stringResource(R.string.monthly_budget_title))
        append(": ")
        append(spentFormatted)
        if (progress.hasBudget) {
            append(" ")
            append(stringResource(R.string.budget_of_limit_short, progress.limitText))
            append(", ${progress.percent}%")
        }
        append(". ")
        append(statusText)
    }

    FinanceCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.monthly_budget_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            MonthPickerChip(monthLabel, monthDescription, onOpenMonthPicker)
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = spentFormatted,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.Bold,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (progress.hasBudget) {
                        Text(
                            text = stringResource(R.string.budget_of_limit_short, progress.limitText),
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                    }
                }
                if (progress.hasBudget) {
                    Text(
                        text = "${progress.percent}%",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = if (progress.isOverspent || progress.isWarning) barColor else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .semantics { contentDescription = barDescription },
            ) {
                if (progress.hasBudget && progress.fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.fraction.coerceIn(0.02f, 1f))
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(barColor),
                    )
                }
            }

            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = statusColor,
            )
        }

        Spacer(Modifier.height(2.dp))
        DashboardInsightsActionButton(onClick = onOpenInsights)
    }
}

@Composable
private fun MonthPickerChip(monthLabel: String, contentDesc: String, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = contentDesc },
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(monthLabel, style = MaterialTheme.typography.labelMedium)
            Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
        }
    }
}

/** Single honest navigation row inside the Monthly Budget card opening the unified Insights screen. */
@Composable
private fun DashboardInsightsActionButton(onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = TrendsLineIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.view_insights_and_trends),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** Unified Insights screen combining multi-month Trends, Categories, and a Budgets & goals link card. */
@Composable
internal fun InsightsRoute(
    month: String?,
    dashboardViewModel: PlanningViewModel,
    reportViewModel: PlanningViewModel,
    onAccounts: () -> Unit,
    onOpenBudgets: () -> Unit,
    onOpenCategory: (category: String, start: String, end: String) -> Unit = { _, _, _ -> },
    onBack: () -> Unit,
) {
    val anchorMonth = runCatching { month?.let(YearMonth::parse) }.getOrNull() ?: YearMonth.parse(currentMonth())
    val dashboardState by dashboardViewModel.state.collectAsStateWithLifecycle()
    val reportState by reportViewModel.state.collectAsStateWithLifecycle()

    var activeTab by rememberSaveable { mutableStateOf(InsightsTab.TRENDS) }
    var selectedPreset by rememberSaveable { mutableStateOf(InsightsRangePreset.SIX_MONTHS) }
    var selectedStart by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedEnd by rememberSaveable { mutableStateOf<String?>(null) }
    var rangeSheetOpen by rememberSaveable { mutableStateOf(false) }

    val dashboardQuery = PlanningQuery.Dashboard(anchorMonth.toString())
    val reportQuery = PlanningQuery.Report(selectedStart, selectedEnd)
    LaunchedEffect(dashboardQuery) { dashboardViewModel.load(dashboardQuery) }
    LaunchedEffect(reportQuery) { reportViewModel.load(reportQuery) }

    val dashboard = dashboardState.snapshot.takeIf { dashboardState.query == dashboardQuery } as? PlanningSnapshot.Dashboard
    val report = reportState.snapshot.takeIf { reportState.query == reportQuery } as? PlanningSnapshot.Report

    val presetPrefix = if (selectedPreset == InsightsRangePreset.CUSTOM) null else stringResource(selectedPreset.labelRes)
    val chipLabel = formatRangeChipLabel(
        presetLabel = presetPrefix,
        start = report?.start ?: selectedStart,
        end = report?.end ?: selectedEnd,
    )
    val changeRangeDescription = stringResource(R.string.insights_change_range) +
        if (chipLabel.isNotBlank()) ": $chipLabel" else ""

    FinanceScreen(
        title = R.string.insights_title,
        onBack = onBack,
        trailingAction = {
            if (reportState.signedIn) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .widthIn(max = 176.dp)
                        .clip(MaterialTheme.shapes.small)
                        .clickable(role = Role.Button) { rangeSheetOpen = true }
                        .semantics { contentDescription = changeRangeDescription },
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(14.dp))
                        Text(
                            chipLabel.ifBlank { stringResource(R.string.insights_range_6m) },
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
            }
        },
    ) {
        PlanningStatus(reportState, { reportViewModel.load(reportQuery) }, onAccounts)
        if (report != null) {
            Text(
                stringResource(R.string.planning_range, report.start, report.end),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SummaryCard(report.currency, report.income, report.expenses, report.savings)
            InsightsTabBar(
                activeTab = activeTab,
                onSelect = { activeTab = it },
            )
            when (activeTab) {
                InsightsTab.TRENDS -> {
                    FinanceCard {
                        if (report.trend.isEmpty()) {
                            Text(
                                stringResource(R.string.insights_trend_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            val series = buildDashboardTrendPoints(
                                currency = report.currency,
                                currentMonth = report.trend.last().month,
                                currentBalance = dashboard?.balance ?: "0.00",
                                trend = report.trend,
                            )
                            DashboardTrendChart(
                                series = series,
                                selectedMonthKey = report.trend.last().month,
                            )
                        }
                    }
                }
                InsightsTab.CATEGORIES -> {
                    FinanceCard {
                        SpendingDonutChart(
                            currency = report.currency,
                            totalSpent = report.expenses,
                            categories = report.categories,
                            budgets = report.budgets,
                            showLegend = true,
                            onCategoryClick = { cat -> onOpenCategory(cat, report.start, report.end) },
                        )
                    }
                    CategoryBars(
                        currency = report.currency,
                        categories = report.categories,
                        budgets = report.budgets,
                        title = stringResource(R.string.planning_spending_categories),
                        emptyText = stringResource(R.string.insights_category_empty),
                        onCategoryClick = { cat -> onOpenCategory(cat, report.start, report.end) },
                    )
                }
            }
            BudgetsAndGoalsLinkCard(
                summary = summarizeBudgetsAndGoals(report.budgets, report.goals),
                onClick = onOpenBudgets,
            )
        }
    }

    if (rangeSheetOpen && reportState.signedIn) {
        var draftPreset by rememberSaveable { mutableStateOf(selectedPreset) }
        var draftStart by rememberSaveable { mutableStateOf(selectedStart ?: report?.start.orEmpty()) }
        var draftEnd by rememberSaveable { mutableStateOf(selectedEnd ?: report?.end.orEmpty()) }
        val customValid = draftPreset != InsightsRangePreset.CUSTOM || validDateRange(draftStart, draftEnd)

        FinanceSheet(
            title = stringResource(R.string.insights_range_sheet_title),
            onDismiss = { rangeSheetOpen = false },
            action = stringResource(R.string.insights_apply_range),
            enabled = customValid,
            onSubmit = {
                selectedPreset = draftPreset
                if (draftPreset == InsightsRangePreset.CUSTOM) {
                    selectedStart = draftStart
                    selectedEnd = draftEnd
                } else {
                    val (start, end) = resolvePresetDateRange(draftPreset, anchorMonth)
                    selectedStart = start
                    selectedEnd = end
                }
                rangeSheetOpen = false
            },
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                InsightsRangePreset.entries.forEach { preset ->
                    FilterChip(
                        selected = draftPreset == preset,
                        onClick = { draftPreset = preset },
                        label = { Text(stringResource(preset.labelRes)) },
                    )
                }
            }
            if (draftPreset == InsightsRangePreset.CUSTOM) {
                FinanceDateField(
                    value = draftStart,
                    label = stringResource(R.string.planning_start_date),
                    onDateSelected = { draftStart = it.toString() },
                    enabled = true,
                )
                FinanceDateField(
                    value = draftEnd,
                    label = stringResource(R.string.planning_end_date),
                    onDateSelected = { draftEnd = it.toString() },
                    enabled = true,
                )
                if (!customValid) {
                    Text(
                        stringResource(R.string.planning_invalid_dates),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

/** 2-tab segmented control switching between Trends and Categories inside Insights. */
@Composable
private fun InsightsTabBar(
    activeTab: InsightsTab,
    onSelect: (InsightsTab) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            InsightsTabButton(
                icon = TrendsLineIcon,
                label = stringResource(R.string.dashboard_trends),
                isSelected = activeTab == InsightsTab.TRENDS,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(InsightsTab.TRENDS) },
            )
            InsightsTabButton(
                icon = DashboardGridIcon,
                label = stringResource(R.string.dashboard_categories),
                isSelected = activeTab == InsightsTab.CATEGORIES,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(InsightsTab.CATEGORIES) },
            )
        }
    }
}

@Composable
private fun InsightsTabButton(
    icon: ImageVector,
    label: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(9.dp)
    Surface(
        modifier = modifier
            .heightIn(min = 42.dp)
            .clip(shape)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { selected = isSelected },
        shape = shape,
        color = if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent,
        border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)) else null,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Navigates from Insights to the top-level Budgets bottom-navigation tab. */
@Composable
private fun BudgetsAndGoalsLinkCard(
    summary: BudgetsGoalsSummary,
    onClick: () -> Unit,
) {
    val subtitle = if (!summary.hasAny) {
        stringResource(R.string.budgets_and_goals_empty_summary)
    } else {
        val budgetsText = pluralStringResource(R.plurals.insights_budget_count, summary.budgetCount, summary.budgetCount)
        val goalsText = pluralStringResource(R.plurals.insights_goal_count, summary.goalCount, summary.goalCount)
        if (summary.overspentBudgetCount > 0) {
            stringResource(
                R.string.budgets_and_goals_over_summary,
                budgetsText,
                summary.overspentBudgetCount,
                goalsText,
            )
        } else {
            stringResource(R.string.budgets_and_goals_summary, budgetsText, goalsText)
        }
    }

    val shape = MaterialTheme.shapes.medium
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick),
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = BudgetsPieIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.budgets_and_goals_card_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (summary.overspentBudgetCount > 0) {
                        financeColors.expense
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.insights_open_action),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** Nested tonal summary container displayed inside the unified Dashboard hero card. */
@Composable
private fun SummarySubCard(currency: String, income: String, expenses: String, savings: String) {
    val savingsColor = if (savings.startsWith("-")) financeColors.expense else financeColors.savings
    val incomeLabel = stringResource(R.string.income_label)
    val expensesLabel = stringResource(R.string.expenses_label)
    val savingsLabel = stringResource(R.string.net_savings_label)
    val fontScale = LocalDensity.current.fontScale
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
    ) {
        Column(
            Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth >= 240.dp && fontScale < 1.3f) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        SubCardAmount(incomeLabel, formatCurrencyAmount(currency, income), financeColors.income, Modifier.weight(1f))
                        VerticalDivider(
                            Modifier.height(40.dp).padding(horizontal = 10.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                        SubCardAmount(expensesLabel, formatCurrencyAmount(currency, expenses), financeColors.expense, Modifier.weight(1f))
                    }
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FinanceAmount(incomeLabel, formatCurrencyAmount(currency, income), financeColors.income)
                        FinanceAmount(expensesLabel, formatCurrencyAmount(currency, expenses), financeColors.expense)
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    savingsLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    formatCurrencyAmount(currency, savings),
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    color = savingsColor,
                )
            }
        }
    }
}

@Composable
private fun SubCardAmount(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    val (major, minor) = splitDisplayAmount(value)
    val annotated = buildAnnotatedString {
        append(major)
        if (minor.isNotEmpty()) {
            withStyle(SpanStyle(color = color.copy(alpha = 0.7f))) { append(minor) }
        }
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            annotated,
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
    val savingsColor = if (savings.startsWith("-")) financeColors.expense else financeColors.savings
    val incomeLabel = stringResource(R.string.income_label)
    val expensesLabel = stringResource(R.string.expenses_label)
    val savingsLabel = stringResource(R.string.net_savings_label)
    val fontScale = LocalDensity.current.fontScale
    FinanceCard {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 280.dp && fontScale < 1.3f) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SummaryMetricCell(incomeLabel, formatCurrencyAmount(currency, income), financeColors.income, Modifier.weight(1f))
                    VerticalDivider(
                        Modifier.height(36.dp).padding(horizontal = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    SummaryMetricCell(expensesLabel, formatCurrencyAmount(currency, expenses), financeColors.expense, Modifier.weight(1f))
                    VerticalDivider(
                        Modifier.height(36.dp).padding(horizontal = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    SummaryMetricCell(savingsLabel, formatCurrencyAmount(currency, savings), savingsColor, Modifier.weight(1f))
                }
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FinanceAmount(incomeLabel, formatCurrencyAmount(currency, income), financeColors.income)
                    FinanceAmount(expensesLabel, formatCurrencyAmount(currency, expenses), financeColors.expense)
                    FinanceAmount(savingsLabel, formatCurrencyAmount(currency, savings), savingsColor)
                }
            }
        }
    }
}

@Composable
private fun SummaryMetricCell(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            value,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
