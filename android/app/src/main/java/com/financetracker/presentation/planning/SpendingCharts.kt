package com.financetracker.presentation.planning

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.financetracker.R
import com.financetracker.domain.planning.Budget
import com.financetracker.domain.planning.CategoryTotal
import com.financetracker.domain.planning.MonthTotal
import com.financetracker.domain.transactions.CategoryCatalog
import com.financetracker.domain.transactions.LedgerKind
import com.financetracker.presentation.components.FinanceBadge
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.formatCurrencyAmount
import com.financetracker.presentation.theme.financeColors
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.hypot

internal data class DashboardTrendPoint(
    val monthKey: String,
    val label: String,
    val balance: Double,
    val income: Double,
    val expenses: Double,
    val balanceText: String,
    val incomeText: String,
    val expensesText: String,
)

internal data class DashboardTrendSeries(
    val points: List<DashboardTrendPoint>,
    val isSample: Boolean,
)

/** Visual scale only. All displayed amounts come from the server's decimal strings. */
internal fun chartFraction(amount: String, scale: Double): Float {
    if (!scale.isFinite() || scale <= 0.0) return 0f
    val value = amount.toDoubleOrNull()?.takeIf(Double::isFinite) ?: return 0f
    return (value / scale).coerceIn(0.0, 1.0).toFloat()
}

internal fun shortMonthLabel(monthKey: String): String =
    runCatching {
        YearMonth.parse(monthKey).month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
    }.getOrDefault(monthKey.takeLast(2))

private fun formatChartMoney(currency: String, value: Double): String =
    formatCurrencyAmount(currency, String.format(Locale.US, "%.2f", value))

/**
 * Builds a 6-month trend series for the Dashboard composite chart.
 * Uses real backend values whenever at least 2 months are available; otherwise falls back to a
 * clearly flagged sample series ending on [currentMonth] so the visual stays informative without
 * misrepresenting server totals.
 */
internal fun buildDashboardTrendPoints(
    currency: String,
    currentMonth: String,
    currentBalance: String,
    trend: List<MonthTotal>,
): DashboardTrendSeries {
    if (trend.size >= 2) {
        val anchorBalance = currentBalance.toDoubleOrNull()?.takeIf(Double::isFinite) ?: 0.0
        val runningBalances = DoubleArray(trend.size)
        var cursor = anchorBalance
        for (i in trend.indices.reversed()) {
            runningBalances[i] = cursor
            val income = trend[i].income.toDoubleOrNull()?.takeIf(Double::isFinite) ?: 0.0
            val expenses = trend[i].expenses.toDoubleOrNull()?.takeIf(Double::isFinite) ?: 0.0
            cursor -= (income - expenses)
        }
        val points = trend.mapIndexed { index, row ->
            val inc = row.income.toDoubleOrNull()?.takeIf(Double::isFinite) ?: 0.0
            val exp = row.expenses.toDoubleOrNull()?.takeIf(Double::isFinite) ?: 0.0
            DashboardTrendPoint(
                monthKey = row.month,
                label = shortMonthLabel(row.month),
                balance = runningBalances[index],
                income = inc,
                expenses = exp,
                balanceText = formatChartMoney(currency, runningBalances[index]),
                incomeText = formatCurrencyAmount(currency, row.income),
                expensesText = formatCurrencyAmount(currency, row.expenses),
            )
        }
        return DashboardTrendSeries(points, isSample = false)
    }

    val endMonth = runCatching { YearMonth.parse(currentMonth) }.getOrDefault(YearMonth.of(2026, 12))
    val sampleIncome = listOf(18500.0, 22400.0, 19800.0, 26500.0, 24100.0, 28900.0)
    val sampleExpenses = listOf(12200.0, 14800.0, 16100.0, 13900.0, 15400.0, 14200.0)
    val sampleBalance = listOf(6300.0, 13900.0, 17600.0, 30200.0, 38900.0, 53600.0)
    val points = List(6) { index ->
        val month = endMonth.minusMonths((5 - index).toLong()).toString()
        DashboardTrendPoint(
            monthKey = month,
            label = shortMonthLabel(month),
            balance = sampleBalance[index],
            income = sampleIncome[index],
            expenses = sampleExpenses[index],
            balanceText = formatChartMoney(currency, sampleBalance[index]),
            incomeText = formatChartMoney(currency, sampleIncome[index]),
            expensesText = formatChartMoney(currency, sampleExpenses[index]),
        )
    }
    return DashboardTrendSeries(points, isSample = true)
}

/**
 * Layered balance line + income/expense vertical bars chart inspired by the Dashboard reference.
 * Static Compose Canvas rendering keeps motion calm and matches light/dark theme tokens.
 */
@Composable
internal fun DashboardTrendChart(
    series: DashboardTrendSeries,
    selectedMonthKey: String,
) {
    val points = series.points
    if (points.isEmpty()) return

    var tappedKey by rememberSaveable(series.isSample) { mutableStateOf<String?>(null) }
    val selectedIndex = points.indexOfFirst { it.monthKey == tappedKey }
        .takeIf { it >= 0 }
        ?: points.indexOfFirst { it.monthKey == selectedMonthKey }.takeIf { it >= 0 }
        ?: points.lastIndex
    val active = points[selectedIndex]

    val balanceColor = financeColors.savings
    val incomeColor = financeColors.income
    val expenseColor = financeColors.expense
    val surfaceColor = MaterialTheme.colorScheme.surface
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    val chartDescription = buildString {
        if (series.isSample) append("Sample chart. ")
        append("${active.label}: Balance ${active.balanceText}, Income ${active.incomeText}, Expenses ${active.expensesText}.")
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Legend + optional Sample chart badge
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.align(Alignment.CenterVertically),
            ) {
                LegendDotLabel(stringResource(R.string.chart_balance_label), balanceColor)
                LegendDotLabel(stringResource(R.string.income_label), incomeColor)
                LegendDotLabel(stringResource(R.string.expenses_label), expenseColor)
            }
            if (series.isSample) {
                FinanceBadge(stringResource(R.string.chart_sample_badge), onSurfaceVariant)
            }
        }

        // Layered bar + balance trend line Canvas
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .semantics { contentDescription = chartDescription },
        ) {
            val w = size.width
            val h = size.height
            val topPad = 12.dp.toPx()
            val bottomPad = 6.dp.toPx()
            val plotH = (h - topPad - bottomPad).coerceAtLeast(1f)
            val slotW = w / points.size.toFloat()

            val barMax = points.maxOf { maxOf(it.income, it.expenses, 1.0) }
            val minBal = points.minOf { it.balance }
            val maxBal = points.maxOf { it.balance }
            val balSpan = (maxBal - minBal).takeIf { it > 0.0 } ?: 1.0

            // Vertical background guide columns + paired income/expense bars
            val barWidth = (slotW * 0.22f).coerceIn(6.dp.toPx(), 16.dp.toPx())
            val barGap = 3.dp.toPx()
            points.forEachIndexed { idx, point ->
                val cx = slotW * idx + slotW / 2f
                val isSelected = idx == selectedIndex

                // Soft vertical rail behind each month
                val railW = barWidth * 2f + barGap + 8.dp.toPx()
                drawRoundRect(
                    color = if (isSelected) balanceColor.copy(alpha = 0.10f) else trackColor.copy(alpha = 0.45f),
                    topLeft = Offset(cx - railW / 2f, topPad),
                    size = Size(railW, plotH),
                    cornerRadius = CornerRadius(6.dp.toPx()),
                )

                val incH = ((point.income / barMax).coerceIn(0.0, 1.0) * (plotH * 0.85)).toFloat()
                val expH = ((point.expenses / barMax).coerceIn(0.0, 1.0) * (plotH * 0.85)).toFloat()

                drawRoundRect(
                    color = incomeColor.copy(alpha = if (isSelected) 0.72f else 0.28f),
                    topLeft = Offset(cx - barWidth - barGap / 2f, topPad + plotH - incH),
                    size = Size(barWidth, incH.coerceAtLeast(2.dp.toPx())),
                    cornerRadius = CornerRadius(4.dp.toPx()),
                )
                drawRoundRect(
                    color = expenseColor.copy(alpha = if (isSelected) 0.72f else 0.28f),
                    topLeft = Offset(cx + barGap / 2f, topPad + plotH - expH),
                    size = Size(barWidth, expH.coerceAtLeast(2.dp.toPx())),
                    cornerRadius = CornerRadius(4.dp.toPx()),
                )
            }

            // Compute balance line coordinates
            val lineOffsets = points.mapIndexed { idx, point ->
                val x = slotW * idx + slotW / 2f
                val normalized = if (maxBal == minBal) 0.5 else ((point.balance - minBal) / balSpan)
                val y = topPad + plotH * (0.14f + (1f - normalized.toFloat()) * 0.66f)
                Offset(x, y)
            }

            // Soft area fill under the balance line
            if (lineOffsets.size >= 2) {
                val areaPath = Path().apply {
                    moveTo(lineOffsets.first().x, topPad + plotH)
                    lineTo(lineOffsets.first().x, lineOffsets.first().y)
                    for (i in 0 until lineOffsets.lastIndex) {
                        val p0 = lineOffsets[i]
                        val p1 = lineOffsets[i + 1]
                        val midX = (p0.x + p1.x) / 2f
                        cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                    }
                    lineTo(lineOffsets.last().x, topPad + plotH)
                    close()
                }
                drawPath(
                    path = areaPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(balanceColor.copy(alpha = 0.16f), Color.Transparent),
                        startY = topPad,
                        endY = topPad + plotH,
                    ),
                )

                val linePath = Path().apply {
                    moveTo(lineOffsets.first().x, lineOffsets.first().y)
                    for (i in 0 until lineOffsets.lastIndex) {
                        val p0 = lineOffsets[i]
                        val p1 = lineOffsets[i + 1]
                        val midX = (p0.x + p1.x) / 2f
                        cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                    }
                }
                drawPath(
                    path = linePath,
                    color = balanceColor,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }

            // Markers along the balance line
            lineOffsets.forEachIndexed { idx, pt ->
                if (idx == selectedIndex) {
                    drawCircle(color = balanceColor.copy(alpha = 0.22f), radius = 10.dp.toPx(), center = pt)
                    drawCircle(color = surfaceColor, radius = 6.dp.toPx(), center = pt)
                    drawCircle(color = balanceColor, radius = 4.dp.toPx(), center = pt)
                } else {
                    drawCircle(color = surfaceColor, radius = 3.5.dp.toPx(), center = pt)
                    drawCircle(color = balanceColor, radius = 2.dp.toPx(), center = pt)
                }
            }
        }

        // Interactive month labels strip
        Row(Modifier.fillMaxWidth()) {
            points.forEachIndexed { idx, point ->
                val isSelected = idx == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (isSelected) balanceColor.copy(alpha = 0.12f) else Color.Transparent,
                        )
                        .clickable(role = Role.Tab) { tappedKey = point.monthKey }
                        .semantics { selected = isSelected },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = point.label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (isSelected) balanceColor else onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Selected month callout card (exact textual equivalent of the chart point)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        ) {
            Column(
                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        active.monthKey,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (series.isSample) {
                        Text(
                            stringResource(R.string.chart_sample_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = onSurfaceVariant,
                        )
                    }
                }
                CalloutMetricRow(stringResource(R.string.chart_balance_label), active.balanceText, balanceColor)
                CalloutMetricRow(stringResource(R.string.income_label), active.incomeText, incomeColor)
                CalloutMetricRow(stringResource(R.string.expenses_label), active.expensesText, expenseColor)
            }
        }

        if (series.isSample) {
            Text(
                stringResource(R.string.chart_sample_hint, selectedMonthKey),
                style = MaterialTheme.typography.bodySmall,
                color = onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LegendDotLabel(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CalloutMetricRow(label: String, value: String, color: Color) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(color))
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            value,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

internal data class OverallBudgetProgress(
    val hasBudget: Boolean,
    val totalLimit: Double,
    val spentValue: Double,
    val fraction: Float,
    val percent: Int,
    val isWarning: Boolean,
    val isOverspent: Boolean,
    val limitText: String,
    val overageText: String,
    val remainingText: String = "",
)

/**
 * Returns the authoritative total budget limit from an explicit `isTotal` budget when present
 * (avoiding double-counting with category caps), otherwise sums category budgets only.
 */
internal fun authoritativeTotalBudget(budgets: List<Budget>): Double {
    val explicitTotal = budgets
        .filter { it.isTotal }
        .mapNotNull { row -> row.limit.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 } }
        .maxOrNull()
    if (explicitTotal != null && explicitTotal > 0.0) return explicitTotal
    return budgets
        .filterNot { it.isTotal }
        .sumOf { row -> row.limit.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0 }
}

/**
 * Aggregates the selected month's budgets into a single overall circular progress model.
 * Uses an explicit `isTotal` budget when present; otherwise sums configured category limits.
 */
internal fun computeOverallBudgetProgress(
    currency: String,
    spent: String,
    budgets: List<Budget>,
): OverallBudgetProgress {
    val spentValue = spent.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
    val totalLimit = authoritativeTotalBudget(budgets)
    if (totalLimit <= 0.0) {
        return OverallBudgetProgress(
            hasBudget = false,
            totalLimit = 0.0,
            spentValue = spentValue,
            fraction = 0f,
            percent = 0,
            isWarning = false,
            isOverspent = false,
            limitText = "",
            overageText = "",
        )
    }
    val ratio = spentValue / totalLimit
    val percent = (ratio * 100.0).toInt().coerceAtLeast(0)
    val overspent = spentValue > totalLimit
    val warning = !overspent && (ratio >= 0.8 || budgets.any { it.thresholdReached })
    val overage = (spentValue - totalLimit).coerceAtLeast(0.0)
    val remaining = (totalLimit - spentValue).coerceAtLeast(0.0)
    return OverallBudgetProgress(
        hasBudget = true,
        totalLimit = totalLimit,
        spentValue = spentValue,
        fraction = ratio.coerceIn(0.0, 1.0).toFloat(),
        percent = percent,
        isWarning = warning,
        isOverspent = overspent,
        limitText = formatChartMoney(currency, totalLimit),
        overageText = formatChartMoney(currency, overage),
        remainingText = formatChartMoney(currency, remaining),
    )
}

/** Computes a balanced circular progress diameter from the card width and user font scale. */
internal fun computeBudgetRingDiameterDp(availableWidthDp: Float, fontScale: Float): Float {
    val scaleFactor = fontScale.coerceIn(1f, 1.3f)
    val base = if (availableWidthDp.isFinite() && availableWidthDp > 0f) {
        availableWidthDp * 0.56f
    } else {
        164f
    }
    return (base * (1f + (scaleFactor - 1f) * 0.35f)).coerceIn(156f, 200f)
}

/**
 * Compact circular overall budget progress bar rendered inside the Dashboard hero card.
 * Displays total spent money in the center and shows progress relative to the month's overall budget.
 */
@Composable
internal fun BudgetProgressRing(
    currency: String,
    totalSpent: String,
    budgets: List<Budget>,
) {
    val progress = computeOverallBudgetProgress(currency, totalSpent, budgets)
    val ringColor = when {
        !progress.hasBudget -> MaterialTheme.colorScheme.outlineVariant
        progress.isOverspent -> financeColors.expense
        progress.isWarning -> financeColors.warning
        else -> financeColors.savings
    }
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val formattedSpent = formatCurrencyAmount(currency, totalSpent)
    val spentLabel = stringResource(R.string.spending_circle_label)
    val subLabel = when {
        !progress.hasBudget -> stringResource(R.string.budget_no_limit)
        progress.isOverspent -> stringResource(R.string.budget_over_limit, progress.overageText)
        else -> stringResource(R.string.budget_of_limit, progress.limitText, progress.percent)
    }
    val accessibilityText = "$spentLabel $formattedSpent. $subLabel."
    val fontScale = LocalDensity.current.fontScale

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val diameter = computeBudgetRingDiameterDp(maxWidth.value, fontScale).dp
        val strokeDp = (diameter.value * 0.088f).coerceIn(14f, 17f).dp

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(diameter)
                    .semantics { contentDescription = accessibilityText },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(diameter)) {
                    val strokeWidth = strokeDp.toPx()
                    val inset = strokeWidth / 2f
                    val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                    val topLeft = Offset(inset, inset)
                    val trackStroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)

                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = trackStroke,
                    )

                    if (progress.hasBudget && progress.fraction > 0f) {
                        val sweep = (progress.fraction * 360f).coerceAtLeast(6f)
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = trackStroke,
                        )
                    }
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(horizontal = strokeDp + 12.dp),
                ) {
                    Text(
                        spentLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Text(
                        formattedSpent,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = subLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = when {
                    progress.isOverspent -> financeColors.expense
                    progress.isWarning -> financeColors.warning
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal data class SpendingSlice(
    val name: String,
    val amount: String,
    val value: Double,
    val fraction: Float,
    val percent: Double = (fraction * 100.0),
)

internal data class CategoryBudgetBreakdown(
    val slices: List<SpendingSlice>,
    val hasBudget: Boolean,
    val totalSpent: Double,
    val totalBudget: Double,
    val spentPercent: Double,
    val remainingAmount: Double,
    val remainingPercent: Double,
)

private val FallbackCategoryPalette = listOf(
    Color(0xFF4F46E5), // Indigo
    Color(0xFF059669), // Emerald
    Color(0xFF7C3AED), // Violet
    Color(0xFFD97706), // Amber
    Color(0xFF0891B2), // Cyan
    Color(0xFFEA580C), // Orange
    Color(0xFFDB2777), // Rose
    Color(0xFF0284C7), // Sky
)

/** Returns a deterministic key for a category name so colors match across donut, legend, bars, and drill-down. */
internal fun categoryColorKey(categoryName: String): String {
    if (CategoryCatalog.isBlankOrUncategorized(categoryName)) return "uncategorized"
    return CategoryCatalog.resolveCategory(LedgerKind.EXPENSE, categoryName)?.id
        ?: categoryName.trim().lowercase(Locale.ROOT)
}

/** Deterministic high-contrast color per expense category (shared across donut, legend, bars, and details). */
internal fun categoryChartColor(categoryName: String, fallbackIndex: Int = 0): Color =
    when (categoryColorKey(categoryName)) {
        "food" -> Color(0xFF4F46E5) // Indigo
        "groceries" -> Color(0xFF059669) // Emerald
        "shopping" -> Color(0xFF7C3AED) // Violet
        "transport" -> Color(0xFFD97706) // Amber
        "travel" -> Color(0xFF0891B2) // Cyan
        "housing" -> Color(0xFF0D9488) // Teal
        "bills" -> Color(0xFFEA580C) // Coral/Orange
        "subscriptions" -> Color(0xFF2563EB) // Royal Blue
        "health" -> Color(0xFFDB2777) // Rose
        "entertainment" -> Color(0xFF9333EA) // Purple
        "education" -> Color(0xFF0284C7) // Sky
        "other" -> Color(0xFF64748B) // Slate
        "uncategorized" -> Color(0xFFDC2626) // Red
        else -> FallbackCategoryPalette[fallbackIndex.mod(FallbackCategoryPalette.size).let { if (it < 0) -it else it }]
    }

/** Builds normalized donut segments for spending by category (largest first). */
internal fun buildSpendingSlices(categories: List<CategoryTotal>): List<SpendingSlice> =
    buildCategoryBudgetBreakdown(
        categories = categories,
        totalSpent = categories.sumOf { it.amount.toDoubleOrNull()?.takeIf { v -> v.isFinite() && v > 0.0 } ?: 0.0 }.toString(),
        budgets = emptyList(),
    ).slices

/**
 * Computes per-category donut fractions and percentages against total budget when configured,
 * falling back to share of total spending when no positive budgets exist.
 */
internal fun buildCategoryBudgetBreakdown(
    categories: List<CategoryTotal>,
    totalSpent: String,
    budgets: List<Budget>,
): CategoryBudgetBreakdown {
    val parsed = categories.mapNotNull { row ->
        val value = row.amount.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 } ?: return@mapNotNull null
        row to value
    }.sortedByDescending { it.second }

    val sumSpent = parsed.sumOf { it.second }
    val spentValue = totalSpent.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: sumSpent
    val effectiveSpent = if (spentValue > 0.0) spentValue else sumSpent
    val totalBudget = authoritativeTotalBudget(budgets)
    val hasBudget = totalBudget > 0.0
    val denominator = if (hasBudget) totalBudget else sumSpent

    if (denominator <= 0.0 || parsed.isEmpty()) {
        val rem = if (hasBudget) (totalBudget - effectiveSpent).coerceAtLeast(0.0) else 0.0
        val remPct = if (hasBudget && totalBudget > 0.0) (rem / totalBudget) * 100.0 else 0.0
        val usedPct = if (hasBudget && totalBudget > 0.0) (effectiveSpent / totalBudget) * 100.0 else 0.0
        return CategoryBudgetBreakdown(
            slices = emptyList(),
            hasBudget = hasBudget,
            totalSpent = effectiveSpent,
            totalBudget = totalBudget,
            spentPercent = usedPct,
            remainingAmount = rem,
            remainingPercent = remPct,
        )
    }

    val slices = parsed.map { (row, value) ->
        val ratio = value / denominator
        SpendingSlice(
            name = row.name,
            amount = row.amount,
            value = value,
            fraction = ratio.coerceIn(0.0, 1.0).toFloat(),
            percent = ratio * 100.0,
        )
    }
    val remaining = if (hasBudget) (totalBudget - effectiveSpent).coerceAtLeast(0.0) else 0.0
    val remainingPercent = if (hasBudget) (remaining / totalBudget) * 100.0 else 0.0
    val spentPercent = if (hasBudget) (effectiveSpent / totalBudget) * 100.0 else 100.0
    return CategoryBudgetBreakdown(
        slices = slices,
        hasBudget = hasBudget,
        totalSpent = effectiveSpent,
        totalBudget = totalBudget,
        spentPercent = spentPercent,
        remainingAmount = remaining,
        remainingPercent = remainingPercent,
    )
}

/** Hit-tests a tap offset relative to the donut center against rendered slice arcs. */
internal fun hitTestDonutSlice(
    dx: Float,
    dy: Float,
    innerRadius: Float,
    outerRadius: Float,
    slices: List<SpendingSlice>,
): SpendingSlice? {
    if (slices.isEmpty()) return null
    val dist = hypot(dx, dy)
    if (dist < innerRadius || dist > outerRadius) return null

    var angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())) + 90.0
    if (angleDeg < 0.0) angleDeg += 360.0

    val fractionSum = slices.sumOf { it.fraction.toDouble() }
    val scale = if (fractionSum > 1.0) 1.0 / fractionSum else 1.0
    var cursor = 0.0
    slices.forEach { slice ->
        val sweep = slice.fraction.toDouble() * scale * 360.0
        if (angleDeg >= cursor && angleDeg < cursor + sweep) return slice
        cursor += sweep
    }
    return null
}

private fun formatPercentOneDecimal(value: Double): String =
    String.format(Locale.US, "%.1f%%", value.coerceAtLeast(0.0))

/**
 * Clean spending donut ring displaying total spent in the center, consistent per-category
 * colors, budget-based (or spending-based fallback) percentage legend pills, and tap hit-testing.
 */
@Composable
internal fun SpendingDonutChart(
    currency: String,
    totalSpent: String,
    categories: List<CategoryTotal>,
    budgets: List<Budget> = emptyList(),
    showLegend: Boolean = true,
    onCategoryClick: ((String) -> Unit)? = null,
) {
    val breakdown = buildCategoryBudgetBreakdown(categories, totalSpent, budgets)
    val slices = breakdown.slices
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val formattedSpent = formatCurrencyAmount(currency, totalSpent)
    val centerTopLabel = if (breakdown.hasBudget) {
        stringResource(R.string.donut_used_label, formatPercentOneDecimal(breakdown.spentPercent))
    } else {
        stringResource(R.string.spending_circle_label)
    }
    val accessibilityText = if (slices.isEmpty()) {
        "$centerTopLabel $formattedSpent. ${stringResource(R.string.spending_circle_empty)}"
    } else {
        "$centerTopLabel $formattedSpent. " + slices.joinToString(", ") {
            "${it.name} ${formatPercentOneDecimal(it.percent)}"
        }
    }

    val fractionSum = slices.sumOf { it.fraction.toDouble() }
    val arcScale = if (fractionSum > 1.0) 1.0 / fractionSum else 1.0

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(168.dp)
                .semantics { contentDescription = accessibilityText },
            contentAlignment = Alignment.Center,
        ) {
            val tapModifier = if (onCategoryClick != null && slices.isNotEmpty()) {
                Modifier
                    .size(168.dp)
                    .pointerInput(slices) {
                        detectTapGestures { offset ->
                            val strokePx = 18.dp.toPx()
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val outer = minOf(cx, cy) + 6.dp.toPx()
                            val inner = (minOf(cx, cy) - strokePx - 8.dp.toPx()).coerceAtLeast(0f)
                            val hit = hitTestDonutSlice(offset.x - cx, offset.y - cy, inner, outer, slices)
                            if (hit != null) onCategoryClick(hit.name)
                        }
                    }
            } else {
                Modifier.size(168.dp)
            }
            Canvas(tapModifier) {
                val strokeWidth = 18.dp.toPx()
                val inset = strokeWidth / 2f
                val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                val topLeft = Offset(inset, inset)
                val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Butt)

                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = stroke,
                )

                if (slices.size == 1 && (!breakdown.hasBudget || slices.first().fraction * arcScale >= 0.999)) {
                    drawArc(
                        color = categoryChartColor(slices.first().name, 0),
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                    )
                } else if (slices.isNotEmpty()) {
                    var startAngle = -90f
                    val gapDegrees = if (slices.size > 1) 2.5f else 0f
                    slices.forEachIndexed { index, slice ->
                        val rawSweep = (slice.fraction.toDouble() * arcScale * 360.0).toFloat()
                        val sweep = (rawSweep - gapDegrees).coerceAtLeast(1.5f)
                        drawArc(
                            color = categoryChartColor(slice.name, index),
                            startAngle = startAngle,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = stroke,
                        )
                        startAngle += rawSweep
                    }
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.padding(horizontal = 24.dp),
            ) {
                Text(
                    centerTopLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Text(
                    formattedSpent,
                    style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (showLegend) {
            if (slices.isEmpty()) {
                Text(
                    stringResource(R.string.spending_circle_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    slices.chunked(2).forEachIndexed { rowIndex, rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowItems.forEachIndexed { colIndex, slice ->
                                val colorIndex = rowIndex * 2 + colIndex
                                DonutLegendPill(
                                    name = slice.name,
                                    percentText = formatPercentOneDecimal(slice.percent),
                                    color = categoryChartColor(slice.name, colorIndex),
                                    modifier = Modifier.weight(1f),
                                    onClick = onCategoryClick?.let { handler -> { handler(slice.name) } },
                                )
                            }
                            if (rowItems.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    if (breakdown.hasBudget) {
                        val remText = "${formatChartMoney(currency, breakdown.remainingAmount)} (${formatPercentOneDecimal(breakdown.remainingPercent)})"
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant))
                                    Text(
                                        stringResource(R.string.donut_remaining_budget),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    remText,
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Text(
                        text = if (breakdown.hasBudget) {
                            stringResource(R.string.donut_budget_basis, formatChartMoney(currency, breakdown.totalBudget))
                        } else {
                            stringResource(R.string.donut_no_budget_basis)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun DonutLegendPill(
    name: String,
    percentText: String,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)?,
) {
    val shape = RoundedCornerShape(10.dp)
    val base = modifier
        .heightIn(min = 42.dp)
        .clip(shape)
    val finalModifier = if (onClick != null) {
        base.clickable(role = Role.Button, onClick = onClick)
    } else {
        base
    }
    Surface(
        modifier = finalModifier,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = percentText,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

/**
 * Color-matched horizontal category breakdown rows WITHOUT percentages
 * (percentages live strictly in the donut legend above). Each row is tappable when
 * [onCategoryClick] is provided.
 */
@Composable
internal fun CategoryBars(
    currency: String,
    categories: List<CategoryTotal>,
    budgets: List<Budget> = emptyList(),
    title: String = "Spending by category",
    emptyText: String = "No category spending for this period.",
    onCategoryClick: ((String) -> Unit)? = null,
) {
    FinanceCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (onCategoryClick != null && categories.isNotEmpty()) {
                Text(
                    stringResource(R.string.category_tap_to_view),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (categories.isEmpty()) {
            Text(emptyText, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@FinanceCard
        }
        val sorted = categories.sortedByDescending { it.amount.toDoubleOrNull() ?: 0.0 }
        val totalBudget = authoritativeTotalBudget(budgets)
        val maxCategory = sorted.maxOf { it.amount.toDoubleOrNull() ?: 0.0 }
        val scale = if (totalBudget > 0.0) totalBudget else maxCategory

        sorted.forEachIndexed { index, category ->
            val color = categoryChartColor(category.name, index)
            val rowModifier = if (onCategoryClick != null) {
                val cd = stringResource(R.string.category_view_transactions_cd, category.name)
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) { onCategoryClick(category.name) }
                    .semantics { contentDescription = cd }
                    .padding(horizontal = 4.dp, vertical = 6.dp)
            } else {
                Modifier.fillMaxWidth().padding(vertical = 2.dp)
            }
            Column(modifier = rowModifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(color))
                        Text(
                            text = category.name,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = formatCurrencyAmount(currency, category.amount),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                        if (onCategoryClick != null) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(chartFraction(category.amount, scale))
                            .height(8.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(color),
                    )
                }
            }
        }
    }
}
