package com.financetracker.presentation.planning

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.R
import com.financetracker.domain.planning.Budget
import com.financetracker.domain.planning.BudgetInput
import com.financetracker.domain.planning.PlanningChange
import com.financetracker.domain.planning.PlanningQuery
import com.financetracker.domain.planning.PlanningSnapshot
import com.financetracker.domain.transactions.CategoryCatalog
import com.financetracker.domain.transactions.LedgerKind
import com.financetracker.presentation.components.FinanceButton
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceProgress
import com.financetracker.presentation.components.FinanceTextField
import com.financetracker.presentation.components.formatCurrencyAmount
import com.financetracker.presentation.screens.FinanceScreen
import com.financetracker.presentation.screens.ProfileHeaderButton
import com.financetracker.presentation.screens.shouldShowTopBarProfile
import com.financetracker.presentation.theme.financeColors
import com.financetracker.presentation.transactions.CategoryGlyphBadge
import com.financetracker.presentation.transactions.CategoryPickerSheet
import java.util.Locale

private const val TotalBudgetCategoryName = "Total budget"

internal enum class BudgetsTab {
    TOTAL,
    CATEGORIES,
}

internal data class BudgetAllocation(
    val hasTotalBudget: Boolean,
    val totalLimit: Double,
    val allocated: Double,
    val unallocated: Double,
    val categoryCount: Int,
    val isOverAllocated: Boolean,
)

/** Computes allocated vs. unallocated amounts comparing category caps to the standing total cap. */
internal fun computeBudgetAllocation(
    totalBudget: Budget?,
    categoryBudgets: List<Budget>,
): BudgetAllocation {
    val totalLimit = totalBudget?.limit?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
    val allocated = categoryBudgets.sumOf { row ->
        row.limit.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
    }
    val unallocated = totalLimit - allocated
    return BudgetAllocation(
        hasTotalBudget = totalLimit > 0.0,
        totalLimit = totalLimit,
        allocated = allocated,
        unallocated = unallocated,
        categoryCount = categoryBudgets.size,
        isOverAllocated = totalLimit > 0.0 && allocated > totalLimit,
    )
}

/**
 * Standing Budgets screen (Design Option 2): separates Total budget and Category budgets
 * with a 2-tab segmented control and removes the manual Month input box.
 */
@Composable
internal fun BudgetsRoute(
    viewModel: PlanningViewModel,
    onAccounts: () -> Unit,
    onGoals: () -> Unit,
    onProfile: (() -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val activeMonth = rememberSaveable { currentMonth() }
    var activeTab by rememberSaveable { mutableStateOf(BudgetsTab.TOTAL) }
    var editingTotal by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf(false) }
    var selectedCategoryBudget by remember { mutableStateOf<Budget?>(null) }
    var deleting by remember { mutableStateOf<Budget?>(null) }

    val query = PlanningQuery.Budgets(activeMonth)
    LaunchedEffect(query) {
        if (state.query != query || !state.loading) viewModel.load(query)
    }
    val content = state.snapshot.takeIf { state.query == query } as? PlanningSnapshot.Budgets
    val allBudgets = content?.items.orEmpty()
    val totalBudget = allBudgets.firstOrNull { it.isTotal }
    val categoryBudgets = allBudgets.filterNot { it.isTotal }
    val allocation = computeBudgetAllocation(totalBudget, categoryBudgets)

    FinanceScreen(
        title = R.string.budgets,
        trailingAction = onProfile?.takeIf { shouldShowTopBarProfile(hasBack = false) }?.let { openProfile ->
            { ProfileHeaderButton(onClick = openProfile) }
        },
    ) {
        PlanningStatus(state, { viewModel.load(query) }, onAccounts)
        if (state.signedIn) {
            BudgetsTabBar(
                activeTab = activeTab,
                onSelect = { activeTab = it },
            )
            when (activeTab) {
                BudgetsTab.TOTAL -> TotalBudgetTabContent(
                    totalBudget = totalBudget,
                    allocation = allocation,
                    fallbackCurrency = categoryBudgets.firstOrNull()?.currency ?: "INR",
                    onEditTotal = {
                        viewModel.clearWriteFeedback()
                        editingTotal = true
                    },
                )
                BudgetsTab.CATEGORIES -> CategoryBudgetsTabContent(
                    budgets = categoryBudgets,
                    onAdd = {
                        viewModel.clearWriteFeedback()
                        selectedCategoryBudget = null
                        editingCategory = true
                    },
                    onEdit = { row ->
                        viewModel.clearWriteFeedback()
                        selectedCategoryBudget = row
                        editingCategory = true
                    },
                    onDelete = { row ->
                        viewModel.clearWriteFeedback()
                        deleting = row
                    },
                )
            }
            SavingsGoalsLinkCard(onClick = onGoals)
        }
    }

    if (editingTotal && state.signedIn) {
        TotalBudgetEditor(
            budget = totalBudget,
            activeMonth = activeMonth,
            state = state,
            onDismiss = { editingTotal = false },
            onDelete = totalBudget?.let { target ->
                {
                    editingTotal = false
                    deleting = target
                }
            },
            onSave = { input ->
                viewModel.change(PlanningChange.SaveBudget(totalBudget?.id, input), query) {
                    editingTotal = false
                }
            },
        )
    }

    if (editingCategory && state.signedIn) {
        CategoryBudgetEditor(
            budget = selectedCategoryBudget,
            activeMonth = activeMonth,
            categories = content?.categories.orEmpty(),
            state = state,
            onDismiss = { editingCategory = false },
            onSave = { input ->
                viewModel.change(PlanningChange.SaveBudget(selectedCategoryBudget?.id, input), query) {
                    editingCategory = false
                }
            },
        )
    }

    deleting?.takeIf { state.signedIn }?.let { row ->
        PlanningEditor(
            title = stringResource(if (row.isTotal) R.string.budgets_delete_total else R.string.planning_delete_budget),
            state = state,
            onDismiss = { deleting = null },
            onSave = { viewModel.change(PlanningChange.DeleteBudget(row.id), query) { deleting = null } },
            action = stringResource(R.string.planning_delete),
        ) {
            Text(stringResource(R.string.planning_ledger_unchanged))
        }
    }
}

@Composable
private fun SavingsGoalsLinkCard(onClick: () -> Unit) {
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
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.planning_goals),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.budgets_goals_card_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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

@Composable
private fun BudgetsTabBar(
    activeTab: BudgetsTab,
    onSelect: (BudgetsTab) -> Unit,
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
            BudgetsTabButton(
                label = stringResource(R.string.budgets_tab_total),
                isSelected = activeTab == BudgetsTab.TOTAL,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(BudgetsTab.TOTAL) },
            )
            BudgetsTabButton(
                label = stringResource(R.string.budgets_tab_categories),
                isSelected = activeTab == BudgetsTab.CATEGORIES,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(BudgetsTab.CATEGORIES) },
            )
        }
    }
}

@Composable
private fun BudgetsTabButton(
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
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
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

@Composable
private fun TotalBudgetTabContent(
    totalBudget: Budget?,
    allocation: BudgetAllocation,
    fallbackCurrency: String,
    onEditTotal: () -> Unit,
) {
    if (totalBudget == null) {
        FinanceCard {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.budgets_total_empty_title),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.budgets_total_empty_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                FinanceButton(stringResource(R.string.budgets_set_total), onEditTotal)
            }
        }
        return
    }

    val currency = totalBudget.currency.ifBlank { fallbackCurrency }
    FinanceCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BudgetProgressRing(
                currency = currency,
                totalSpent = totalBudget.spent,
                budgets = listOf(totalBudget),
            )
            OutlinedButton(
                onClick = onEditTotal,
                shape = MaterialTheme.shapes.small,
            ) {
                Text(stringResource(R.string.budgets_edit_total))
            }
        }
    }

    val categoryCountText = pluralStringResource(
        R.plurals.budgets_category_count,
        allocation.categoryCount,
        allocation.categoryCount,
    )
    val fontScale = LocalDensity.current.fontScale
    FinanceCard {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val allocatedFormatted = formatCurrencyAmount(currency, String.format(Locale.US, "%.2f", allocation.allocated))
            val unallocatedAbs = formatCurrencyAmount(
                currency,
                String.format(Locale.US, "%.2f", kotlin.math.abs(allocation.unallocated)),
            )
            val unallocatedLabel = stringResource(
                if (allocation.isOverAllocated) R.string.budgets_over_allocated_label else R.string.budgets_unallocated_label,
            )
            val unallocatedColor = if (allocation.isOverAllocated) financeColors.expense else financeColors.income

            if (maxWidth >= 260.dp && fontScale < 1.3f) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AllocationCell(
                        label = stringResource(R.string.budgets_allocated_label),
                        amount = allocatedFormatted,
                        hint = categoryCountText,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    VerticalDivider(
                        Modifier.height(44.dp).padding(horizontal = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    AllocationCell(
                        label = unallocatedLabel,
                        amount = unallocatedAbs,
                        hint = if (allocation.isOverAllocated) {
                            stringResource(R.string.budgets_over_allocated_label)
                        } else {
                            stringResource(R.string.budgets_buffer_hint)
                        },
                        color = unallocatedColor,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AllocationCell(
                        label = stringResource(R.string.budgets_allocated_label),
                        amount = allocatedFormatted,
                        hint = categoryCountText,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    AllocationCell(
                        label = unallocatedLabel,
                        amount = unallocatedAbs,
                        hint = if (allocation.isOverAllocated) {
                            stringResource(R.string.budgets_over_allocated_label)
                        } else {
                            stringResource(R.string.budgets_buffer_hint)
                        },
                        color = unallocatedColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun AllocationCell(
    label: String,
    amount: String,
    hint: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = amount,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = hint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CategoryBudgetsTabContent(
    budgets: List<Budget>,
    onAdd: () -> Unit,
    onEdit: (Budget) -> Unit,
    onDelete: (Budget) -> Unit,
) {
    if (budgets.isEmpty()) {
        FinanceCard {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.budgets_categories_empty_title),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.budgets_categories_empty_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                FinanceButton(stringResource(R.string.budgets_add_category), onAdd)
            }
        }
        return
    }

    budgets.forEachIndexed { index, row ->
        CategoryBudgetCard(
            row = row,
            colorIndex = index,
            onEdit = { onEdit(row) },
            onDelete = { onDelete(row) },
        )
    }
    OutlinedButton(
        onClick = onAdd,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(
            text = stringResource(R.string.budgets_add_category),
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

@Composable
private fun CategoryBudgetCard(
    row: Budget,
    colorIndex: Int,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val accent = when {
        row.overspent -> financeColors.expense
        row.thresholdReached -> financeColors.warning
        else -> categoryChartColor(row.category, colorIndex)
    }
    FinanceCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CategoryGlyphBadge(
                kind = LedgerKind.EXPENSE,
                category = row.category,
                labelForA11y = row.category,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = row.category,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(
                        R.string.planning_budget_used,
                        formatCurrencyAmount(row.currency, row.spent),
                        formatCurrencyAmount(row.currency, row.limit),
                        row.utilization,
                    ),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        FinanceProgress(chartFraction(row.utilization, 100.0), accent)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val remainingRes = if (row.overspent) R.string.planning_over_budget else R.string.planning_remaining
            Text(
                text = stringResource(
                    remainingRes,
                    formatCurrencyAmount(row.currency, if (row.overspent) row.overage else row.remaining),
                ),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = if (row.overspent) financeColors.expense else if (row.thresholdReached) financeColors.warning else financeColors.savings,
            )
            row.threshold?.let { threshold ->
                Text(
                    text = stringResource(
                        if (row.thresholdReached) R.string.planning_alert_reached else R.string.planning_alert_at,
                        threshold,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (row.thresholdReached) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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
    Text(
        stringResource(
            R.string.planning_budget_used,
            formatCurrencyAmount(row.currency, row.spent),
            formatCurrencyAmount(row.currency, row.limit),
            row.utilization,
        ),
    )
    FinanceProgress(chartFraction(row.utilization, 100.0), accent)
    val remaining = if (row.overspent) R.string.planning_over_budget else R.string.planning_remaining
    Text(
        stringResource(remaining, formatCurrencyAmount(row.currency, if (row.overspent) row.overage else row.remaining)),
        color = accent,
    )
    row.threshold?.let { threshold ->
        Text(
            stringResource(if (row.thresholdReached) R.string.planning_alert_reached else R.string.planning_alert_at, threshold),
            color = if (row.thresholdReached) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun TotalBudgetEditor(
    budget: Budget?,
    activeMonth: String,
    state: PlanningState,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (BudgetInput) -> Unit,
) {
    var amount by rememberSaveable { mutableStateOf(budget?.limit.orEmpty()) }
    var threshold by rememberSaveable { mutableStateOf(if (budget == null) "80" else budget.threshold?.toString().orEmpty()) }
    var validation by remember { mutableStateOf<String?>(null) }
    val invalid = stringResource(R.string.budgets_total_validation)
    PlanningEditor(
        title = stringResource(if (budget == null) R.string.budgets_set_total else R.string.budgets_edit_total),
        state = state,
        onDismiss = onDismiss,
        validation = validation,
        onSave = {
            val warning = threshold.trim().toIntOrNull()
            if (amount.isBlank() || (threshold.isNotBlank() && (warning == null || warning !in 1..100))) {
                validation = invalid
            } else {
                validation = null
                onSave(
                    BudgetInput(
                        month = budget?.month ?: activeMonth,
                        category = TotalBudgetCategoryName,
                        amount = amount.trim(),
                        threshold = warning,
                        isStanding = true,
                        isTotal = true,
                    ),
                )
            }
        },
    ) {
        FinanceTextField(amount, { amount = it }, stringResource(R.string.planning_limit))
        FinanceTextField(threshold, { threshold = it }, stringResource(R.string.planning_threshold))
        if (onDelete != null) {
            TextButton(onClick = onDelete, enabled = !state.saving) {
                Text(stringResource(R.string.budgets_delete_total), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun CategoryBudgetEditor(
    budget: Budget?,
    activeMonth: String,
    categories: List<String>,
    state: PlanningState,
    onDismiss: () -> Unit,
    onSave: (BudgetInput) -> Unit,
) {
    var category by rememberSaveable { mutableStateOf(budget?.category.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(budget?.limit.orEmpty()) }
    var threshold by rememberSaveable { mutableStateOf(if (budget == null) "80" else budget.threshold?.toString().orEmpty()) }
    var validation by remember { mutableStateOf<String?>(null) }
    var showPicker by remember { mutableStateOf(false) }
    val invalid = stringResource(R.string.planning_budget_validation)

    PlanningEditor(
        title = stringResource(if (budget == null) R.string.planning_create_budget else R.string.planning_edit_budget),
        state = state,
        onDismiss = onDismiss,
        validation = validation,
        onSave = {
            val warning = threshold.trim().toIntOrNull()
            if (category.isBlank() || amount.isBlank() ||
                (threshold.isNotBlank() && (warning == null || warning !in 1..100))
            ) {
                validation = invalid
            } else {
                validation = null
                onSave(
                    BudgetInput(
                        month = budget?.month ?: activeMonth,
                        category = category.trim(),
                        amount = amount.trim(),
                        threshold = warning,
                        isStanding = true,
                        isTotal = false,
                    ),
                )
            }
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CategoryGlyphBadge(
                kind = LedgerKind.EXPENSE,
                category = category,
                labelForA11y = category.ifBlank { stringResource(R.string.choose_category_button) },
                onClick = { showPicker = true },
                enabled = !state.saving,
            )
            OutlinedButton(
                onClick = { showPicker = true },
                enabled = !state.saving,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = if (category.isBlank() || CategoryCatalog.isBlankOrUncategorized(category)) {
                        stringResource(R.string.choose_category_button)
                    } else {
                        category
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        BudgetCategory(category, { category = it }, categories)
        FinanceTextField(amount, { amount = it }, stringResource(R.string.planning_limit))
        FinanceTextField(threshold, { threshold = it }, stringResource(R.string.planning_threshold))
    }

    if (showPicker) {
        CategoryPickerSheet(
            kind = LedgerKind.EXPENSE,
            selectedCategory = category,
            onDismiss = { showPicker = false },
            onSelect = { chosen ->
                category = chosen.name
                showPicker = false
            },
        )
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
