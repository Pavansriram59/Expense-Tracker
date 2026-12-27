package com.financetracker.presentation.planning

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.financetracker.domain.planning.CategoryTotal
import com.financetracker.domain.planning.MonthTotal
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
        Text("Cash flow by month", style = MaterialTheme.typography.titleMedium)
        if (months.isEmpty()) {
            Text("No monthly activity recorded.")
            return@FinanceCard
        }
        var selected by rememberSaveable { mutableStateOf<String?>(null) }
        val month = months.firstOrNull { it.month == selected } ?: months.last()
        val scale = months.maxOf { maxOf(it.income.toDoubleOrNull() ?: 0.0, it.expenses.toDoubleOrNull() ?: 0.0) }
        if (months.size > 1) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                months.forEach { row ->
                    FilterChip(selected = row.month == month.month, onClick = { selected = row.month },
                        label = { Text(row.month) })
                }
            }
        } else Text(month.month, style = MaterialTheme.typography.labelLarge)
        AmountBar("Income", currency, month.income, scale, financeColors.income)
        AmountBar("Expenses", currency, month.expenses, scale, financeColors.expense)
    }
}

@Composable
internal fun CategoryBars(currency: String, categories: List<CategoryTotal>, title: String = "Spending by category") {
    FinanceCard {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (categories.isEmpty()) {
            Text("No category spending for this period.")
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
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Text("$currency $amount", style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
        Box(Modifier.fillMaxWidth().height(8.dp).clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceVariant)) {
            Box(Modifier.fillMaxWidth(chartFraction(amount, scale)).height(8.dp).background(color))
        }
    }
}
