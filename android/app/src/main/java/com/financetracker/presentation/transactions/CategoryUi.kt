package com.financetracker.presentation.transactions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.financetracker.R
import com.financetracker.domain.transactions.CategoryCatalog
import com.financetracker.domain.transactions.LedgerKind
import com.financetracker.domain.transactions.TransactionCategory
import com.financetracker.presentation.components.CategoryBillsIcon
import com.financetracker.presentation.components.CategoryCashbackIcon
import com.financetracker.presentation.components.CategoryEducationIcon
import com.financetracker.presentation.components.CategoryEntertainmentIcon
import com.financetracker.presentation.components.CategoryFoodIcon
import com.financetracker.presentation.components.CategoryFreelanceIcon
import com.financetracker.presentation.components.CategoryGroceriesIcon
import com.financetracker.presentation.components.CategoryHealthIcon
import com.financetracker.presentation.components.CategoryHousingIcon
import com.financetracker.presentation.components.CategoryInterestIcon
import com.financetracker.presentation.components.CategoryOtherIcon
import com.financetracker.presentation.components.CategoryOtherIncomeIcon
import com.financetracker.presentation.components.CategoryRefundIcon
import com.financetracker.presentation.components.CategoryReimbursementIcon
import com.financetracker.presentation.components.CategorySalaryIcon
import com.financetracker.presentation.components.CategoryShoppingIcon
import com.financetracker.presentation.components.CategorySubscriptionsIcon
import com.financetracker.presentation.components.CategoryTransportIcon
import com.financetracker.presentation.components.CategoryTravelIcon
import com.financetracker.presentation.components.FinanceSheet
import com.financetracker.presentation.components.TransferArrowIcon
import com.financetracker.presentation.components.UncategorizedAlertIcon
import com.financetracker.presentation.theme.financeColors

internal data class CategoryVisual(
    val icon: ImageVector,
    val tint: Color,
    val container: Color,
    val needsCategory: Boolean,
)

/** Maps a built-in category id to its line-stroke icon. */
internal fun iconForCategoryId(id: String): ImageVector = when (id) {
    "food" -> CategoryFoodIcon
    "groceries" -> CategoryGroceriesIcon
    "shopping" -> CategoryShoppingIcon
    "transport" -> CategoryTransportIcon
    "travel" -> CategoryTravelIcon
    "housing" -> CategoryHousingIcon
    "bills" -> CategoryBillsIcon
    "subscriptions" -> CategorySubscriptionsIcon
    "health" -> CategoryHealthIcon
    "entertainment" -> CategoryEntertainmentIcon
    "education" -> CategoryEducationIcon
    "other" -> CategoryOtherIcon
    "salary" -> CategorySalaryIcon
    "freelance" -> CategoryFreelanceIcon
    "refund" -> CategoryRefundIcon
    "cashback" -> CategoryCashbackIcon
    "interest" -> CategoryInterestIcon
    "reimbursement" -> CategoryReimbursementIcon
    "other_income" -> CategoryOtherIncomeIcon
    else -> CategoryOtherIcon
}

/**
 * Resolves the glyph icon, semantic tint, and uncategorized flag for a transaction.
 * Blank or "Uncategorized" debit/credit entries return a red exclamation mark cue.
 */
@Composable
internal fun categoryVisual(kind: LedgerKind, rawCategory: String?): CategoryVisual {
    if (kind == LedgerKind.TRANSFER) {
        return CategoryVisual(
            icon = TransferArrowIcon,
            tint = financeColors.settlement,
            container = financeColors.settlement.copy(alpha = 0.14f),
            needsCategory = false,
        )
    }
    if (CategoryCatalog.isBlankOrUncategorized(rawCategory)) {
        return CategoryVisual(
            icon = UncategorizedAlertIcon,
            tint = financeColors.expense,
            container = financeColors.expense.copy(alpha = 0.14f),
            needsCategory = true,
        )
    }
    val resolved = CategoryCatalog.resolveCategory(kind, rawCategory)
    val accent = when (resolved?.id) {
        "salary", "freelance", "cashback", "interest", "reimbursement", "other_income" -> financeColors.income
        "refund" -> financeColors.settlement
        "housing", "bills", "subscriptions", "education" -> MaterialTheme.colorScheme.primary
        "food", "groceries", "shopping", "transport", "travel", "health", "entertainment" -> financeColors.savings
        else -> if (kind == LedgerKind.INCOME) financeColors.income else MaterialTheme.colorScheme.onSecondaryContainer
    }
    val icon = if (resolved != null) {
        iconForCategoryId(resolved.id)
    } else if (kind == LedgerKind.INCOME) {
        CategoryOtherIncomeIcon
    } else {
        CategoryOtherIcon
    }
    val container = if (resolved != null) {
        accent.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    return CategoryVisual(
        icon = icon,
        tint = accent,
        container = container,
        needsCategory = false,
    )
}

/** Rounded category icon badge with an optional 48dp accessible tap target to open the picker. */
@Composable
internal fun CategoryGlyphBadge(
    kind: LedgerKind,
    category: String?,
    labelForA11y: String,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    val visual = categoryVisual(kind, category)
    val description = when {
        onClick != null && visual.needsCategory ->
            stringResource(R.string.category_uncategorized_action_cd, labelForA11y)
        onClick != null ->
            stringResource(R.string.category_change_cd, labelForA11y)
        visual.needsCategory ->
            stringResource(R.string.category_uncategorized_cd)
        else -> null
    }
    val modifier = if (onClick != null && kind != LedgerKind.TRANSFER) {
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                if (description != null) contentDescription = description
            }
    } else {
        Modifier
            .size(40.dp)
            .semantics {
                if (description != null) contentDescription = description
            }
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(visual.container),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = visual.icon,
                contentDescription = null,
                tint = visual.tint,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/** Bottom sheet displaying built-in debit or credit categories with icons for quick selection. */
@Composable
internal fun CategoryPickerSheet(
    kind: LedgerKind,
    selectedCategory: String?,
    onDismiss: () -> Unit,
    onSelect: (TransactionCategory) -> Unit,
) {
    val categories = CategoryCatalog.categoriesFor(kind)
    val selectedId = CategoryCatalog.resolveCategory(kind, selectedCategory)?.id
    FinanceSheet(
        title = stringResource(R.string.choose_category_title),
        onDismiss = onDismiss,
    ) {
        val subtitleRes = if (kind == LedgerKind.INCOME) {
            R.string.category_sheet_income_hint
        } else {
            R.string.category_sheet_expense_hint
        }
        Text(
            text = stringResource(subtitleRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            categories.chunked(3).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowItems.forEach { category ->
                        CategoryTile(
                            category = category,
                            kind = kind,
                            isSelected = category.id == selectedId,
                            modifier = Modifier.weight(1f),
                            onClick = { onSelect(category) },
                        )
                    }
                    repeat(3 - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryTile(
    category: TransactionCategory,
    kind: LedgerKind,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val visual = categoryVisual(kind, category.name)
    val shape = RoundedCornerShape(12.dp)
    Surface(
        modifier = modifier
            .heightIn(min = 84.dp)
            .clip(shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { selected = isSelected },
        shape = shape,
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
            },
        ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(visual.container),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = visual.icon,
                    contentDescription = null,
                    tint = visual.tint,
                    modifier = Modifier.size(19.dp),
                )
            }
            Text(
                text = category.name,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
