package com.financetracker.presentation.planning

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.R
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.accounts.formatMinorUnits
import com.financetracker.domain.transactions.CategoryCatalog
import com.financetracker.domain.transactions.LedgerFilter
import com.financetracker.domain.transactions.LedgerKind
import com.financetracker.domain.transactions.Posting
import com.financetracker.domain.transactions.filterCategoryDrillDownPostings
import com.financetracker.presentation.components.FinanceBadge
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceEmptyState
import com.financetracker.presentation.components.FinanceLoadingState
import com.financetracker.presentation.components.FinanceMessage
import com.financetracker.presentation.components.FinancePage
import com.financetracker.presentation.components.UncategorizedAlertIcon
import com.financetracker.presentation.components.formatCurrencyAmount
import com.financetracker.presentation.components.formatIsoDateForFilter
import com.financetracker.presentation.transactions.CategoryPickerSheet
import com.financetracker.presentation.transactions.CompactTransactionRow
import com.financetracker.presentation.transactions.LedgerViewModel
import com.financetracker.presentation.transactions.iconForCategoryId
import java.time.LocalDate
import kotlinx.coroutines.CancellationException

/**
 * Drill-down screen showing non-voided expense transactions for one category and date range
 * selected inside Insights -> Categories, without modifying the main Transactions tab filters.
 */
@Composable
internal fun CategoryTransactionsRoute(
    category: String,
    start: String,
    end: String,
    session: AccountSession?,
    ledgerViewModel: LedgerViewModel,
    onOpenPosting: (Posting) -> Unit,
    onAccounts: () -> Unit,
    onBack: () -> Unit,
) {
    val isUncategorized = CategoryCatalog.isBlankOrUncategorized(category)
    val fromIso = runCatching { formatIsoDateForFilter(LocalDate.parse(start), endOfDay = false) }.getOrDefault("")
    val toIso = runCatching { formatIsoDateForFilter(LocalDate.parse(end), endOfDay = true) }.getOrDefault("")
    val filter = remember(category, fromIso, toIso, isUncategorized) {
        LedgerFilter(
            kind = LedgerKind.EXPENSE,
            category = if (isUncategorized) "" else category,
            from = fromIso,
            to = toIso,
        )
    }

    val ledgerState by ledgerViewModel.state.collectAsStateWithLifecycle()
    val owner = session?.owner
    val feed = remember(owner, filter) {
        owner?.let { ledgerViewModel.observeCategoryPostings(it, filter) }
    }
    val page = if (feed != null) {
        feed.collectAsStateWithLifecycle(initialValue = null).value
    } else {
        null
    }

    var refreshing by remember(owner, filter) { mutableStateOf(false) }
    var refreshError by remember(owner, filter) { mutableStateOf<String?>(null) }
    var retryToken by remember { mutableStateOf(0) }
    var categoryTarget by remember { mutableStateOf<Posting?>(null) }

    LaunchedEffect(session, filter, retryToken) {
        val active = session ?: return@LaunchedEffect
        refreshing = true
        refreshError = null
        try {
            ledgerViewModel.refreshCategoryPostings(active, filter)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            refreshError = "Could not refresh transactions. Showing saved records."
        } finally {
            refreshing = false
        }
    }

    val localById = ledgerState.localChanges
        .filter { it.serverId != null }
        .associateBy { it.serverId }
    val merged = page?.items.orEmpty().map { item -> localById[item.id]?.posting ?: item }
    val filtered = remember(merged, category) {
        filterCategoryDrillDownPostings(merged, category)
    }
    val totalMinor = filtered.sumOf { it.amountMinor }
    val currency = filtered.firstOrNull()?.currency ?: "INR"
    val rangeLabel = formatInsightsRangeLabel(start, end).ifBlank { "$start–$end" }
    val accent = categoryChartColor(category, 0)
    val resolvedIcon = CategoryCatalog.resolveCategory(LedgerKind.EXPENSE, category)?.let { iconForCategoryId(it.id) }
        ?: UncategorizedAlertIcon

    FinancePage(
        title = category.ifBlank { stringResource(R.string.category_uncategorized_label) },
        onBack = onBack,
        trailingAction = {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Text(
                    text = rangeLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        },
    ) {
        if (session == null) {
            Text(stringResource(R.string.planning_sign_in))
            TextButton(onClick = onAccounts) { Text(stringResource(R.string.planning_sign_in_hint)) }
            return@FinancePage
        }
        refreshError?.let { error ->
            FinanceMessage(error, error = true)
            TextButton(onClick = { retryToken++ }) { Text(stringResource(R.string.planning_retry)) }
        }
        if (refreshing && page == null) {
            FinanceLoadingState(stringResource(R.string.planning_loading))
        }

        // Summary Header Card matching category color
        FinanceCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = resolvedIcon,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.category_total_spent_in, rangeLabel),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = formatCurrencyAmount(currency, formatMinorUnits(totalMinor)),
                            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                FinanceBadge(
                    stringResource(R.string.category_drilldown_tx_count, filtered.size),
                    MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }

        if (filtered.isEmpty() && !refreshing) {
            FinanceEmptyState(
                title = stringResource(R.string.category_drilldown_empty),
                message = stringResource(R.string.category_drilldown_empty_hint, category),
            )
        } else if (filtered.isNotEmpty()) {
            FinanceCard {
                Column(Modifier.fillMaxWidth()) {
                    filtered.forEachIndexed { index, posting ->
                        CompactTransactionRow(
                            posting = posting,
                            onCategoryClick = { categoryTarget = posting },
                            onClick = { onOpenPosting(posting) },
                        )
                        if (index < filtered.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                        }
                    }
                }
            }
        }
    }

    categoryTarget?.let { target ->
        CategoryPickerSheet(
            kind = target.kind,
            selectedCategory = target.category,
            onDismiss = { categoryTarget = null },
            onSelect = { chosen ->
                categoryTarget = null
                ledgerViewModel.updateCategory(target, chosen.name)
            },
        )
    }
}
