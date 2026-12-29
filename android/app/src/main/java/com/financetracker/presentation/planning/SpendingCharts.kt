package com.financetracker.presentation.planning

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.financetracker.R
import com.financetracker.domain.planning.CategoryTotal
import com.financetracker.domain.planning.MonthTotal
import com.financetracker.presentation.components.FinanceBadge
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.theme.financeColors

/** Visual scale only. All displayed amounts come from the server's decimal strings. */
internal fun chartFraction(amount: String, scale: Double): Float {
    if (!scale.isFinite() || scale <= 0.0) return 0f
    val value = amount.toDoubleOrNull()?.takeIf(Double::isFinite) ?: return 0f
    return (value / scale).coerceIn(0.0, 1.0).toFloat()
}

@Composable
internal fun CashFlowChart(currency: String, months: List<MonthTotal>) {
    FinanceCard {
        if (months.isEmpty()) {
            Text(stringResource(R.string.cash_flow_title), style = MaterialTheme.typography.titleMedium)
            Text("No monthly activity recorded.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@FinanceCard
        }
        var selected by rememberSaveable { mutableStateOf<String?>(null) }
        val month = months.firstOrNull { it.month == selected } ?: months.last()
        val scale = months.maxOf { maxOf(it.income.toDoubleOrNull() ?: 0.0, it.expenses.toDoubleOrNull() ?: 0.0) }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.cash_flow_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
            if (months.size == 1) {
                FinanceBadge(month.month, MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
        if (months.size > 1) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                months.forEach { row ->
                    FilterChip(selected = row.month == month.month, onClick = { selected = row.month },
                        label = { Text(row.month) })
                }
            }
        }
        AmountBar(stringResource(R.string.income_label), currency, month.income, scale, financeColors.income)
        AmountBar(stringResource(R.string.expenses_label), currency, month.expenses, scale, financeColors.expense)
        if (scale <= 0.0) {
            Text(
                stringResource(R.string.no_activity_month),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun CategoryBars(currency: String, categories: List<CategoryTotal>, title: String = "Spending by category") {
    FinanceCard {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (categories.isEmpty()) {
            Text("No category spending for this period.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@FinanceCard
        }
        val scale = categories.maxOf { it.amount.toDoubleOrNull() ?: 0.0 }
        categories.forEach { category ->
            AmountBar(category.name, currency, category.amount, scale, financeColors.savings)
        }
    }
}

@Composable
private fun AmountBar(label: String, currency: String, amount: String, scale: Double, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(
                "$currency $amount",
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurface,
            )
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
                    .fillMaxWidth(chartFraction(amount, scale))
                    .height(8.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(color),
            )
        }
    }
}
