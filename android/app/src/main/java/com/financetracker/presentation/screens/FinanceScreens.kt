package com.financetracker.presentation.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.financetracker.presentation.components.FinanceButton
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceEmptyState
import com.financetracker.presentation.components.FinanceErrorState
import com.financetracker.presentation.components.FinanceLoadingState
import com.financetracker.presentation.components.FinancePage
import com.financetracker.presentation.components.FinanceSection
import com.financetracker.presentation.components.FinanceTextField
import com.financetracker.presentation.theme.FinanceTheme
import com.financetracker.R

@Composable
internal fun DashboardScreen(
    onPending: () -> Unit, previewBalance: String? = null, onSplits: (() -> Unit)? = null,
    liveBalance: String? = null, reviewPreview: @Composable () -> Unit = {},
    overview: @Composable () -> Unit = {}, details: @Composable () -> Unit = {},
) {
    FinanceScreen(R.string.dashboard) {
        FinanceCard(highlighted = true) {
            Text(stringResource(R.string.balance), style = MaterialTheme.typography.labelLarge)
            Text(
                liveBalance ?: previewBalance ?: stringResource(R.string.balance_unavailable),
                style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
            )
            if (liveBalance == null) {
                Text(stringResource(if (previewBalance == null) R.string.balance_description else R.string.preview_only))
            }
        }
        overview()
        FinanceSection(stringResource(R.string.import_review))
        FinanceCard {
            Text(stringResource(R.string.import_review_description), style = MaterialTheme.typography.bodyMedium)
            reviewPreview()
            FlowRow {
                FinanceButton(stringResource(R.string.pending_transactions), onPending)
                if (onSplits != null) {
                    androidx.compose.material3.TextButton(onClick = onSplits) {
                        Text(stringResource(R.string.split_expenses))
                    }
                }
            }
        }
        details()
    }
}

@Composable
internal fun PlaceholderScreen(
    @StringRes title: Int,
    @StringRes stateTitle: Int,
    @StringRes description: Int,
    @StringRes action: Int? = null,
    onAction: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
) {
    FinanceScreen(title, onBack) {
        FinanceEmptyState(stringResource(stateTitle), stringResource(description))
        if (action != null && onAction != null) FinanceButton(stringResource(action), onAction)
    }
}

@Composable
internal fun SettingsScreen(
    @StringRes title: Int,
    @StringRes action: Int,
    @StringRes description: Int,
    onAction: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    FinanceScreen(title, onBack) {
        SettingsLink(stringResource(action), stringResource(description), onAction)
    }
}

@Composable
internal fun FinanceScreen(
    @StringRes title: Int,
    onBack: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    FinancePage(stringResource(title), onBack) { content() }
}

@Composable
internal fun SettingsLink(title: String, detail: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(detail) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

@Preview(name = "Dashboard light", widthDp = 360, heightDp = 680)
@Preview(name = "Dashboard dark", widthDp = 360, heightDp = 680, uiMode = 0x20)
@Composable
private fun DashboardPreview() {
    FinanceTheme { DashboardScreen(onPending = {}, previewBalance = "₹12,480.00") }
}

@Preview(name = "Large text on a compact screen", widthDp = 320, heightDp = 640, fontScale = 1.5f)
@Composable
private fun PendingPreview() {
    FinanceTheme {
        PlaceholderScreen(R.string.pending_transactions, R.string.pending_empty, R.string.pending_description)
    }
}

@Preview(name = "Component states", widthDp = 380, heightDp = 700)
@Composable
private fun ComponentsPreview() {
    FinanceTheme {
        FinanceScreen(R.string.pending_transactions) {
            FinanceTextField("Example merchant", {}, "Search imports")
            FinanceLoadingState("Loading imports")
            FinanceErrorState("Could not load imports", "Try again.", "Retry", {})
        }
    }
}
