package com.financetracker.presentation.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.financetracker.R
import com.financetracker.presentation.components.FinanceButton
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceEmptyState
import com.financetracker.presentation.components.FinanceErrorState
import com.financetracker.presentation.components.FinanceLoadingState
import com.financetracker.presentation.components.FinanceTextField
import com.financetracker.presentation.theme.FinanceSpacing
import com.financetracker.presentation.theme.FinanceTheme

@Composable
internal fun DashboardScreen(
    onPending: () -> Unit, previewBalance: String? = null, onSplits: (() -> Unit)? = null,
    liveBalance: String? = null, summary: @Composable () -> Unit = {},
) {
    FinanceScreen(R.string.dashboard) {
        FinanceCard(highlighted = true) {
            Text(stringResource(R.string.balance), style = MaterialTheme.typography.titleMedium)
            Text(
                liveBalance ?: previewBalance ?: stringResource(R.string.balance_unavailable),
                style = MaterialTheme.typography.headlineMedium,
            )
            if (liveBalance == null) {
                Text(stringResource(if (previewBalance == null) R.string.balance_description else R.string.preview_only))
            }
        }
        summary()
        FinanceCard {
            Text(stringResource(R.string.import_review), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.import_review_description))
            FinanceButton(stringResource(R.string.pending_transactions), onPending)
        }
        if (onSplits != null) FinanceButton(stringResource(R.string.split_expenses), onSplits)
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
        FinanceCard {
            Text(stringResource(description))
            FinanceButton(stringResource(action), onAction)
        }
    }
}

@Composable
internal fun FinanceScreen(
    @StringRes title: Int,
    onBack: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(FinanceSpacing.large),
                verticalArrangement = Arrangement.spacedBy(FinanceSpacing.medium),
            ) {
                if (onBack != null) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                }
                Text(
                    text = stringResource(title),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium,
                )
                content()
            }
        }
    }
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
