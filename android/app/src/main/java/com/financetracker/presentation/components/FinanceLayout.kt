package com.financetracker.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.financetracker.presentation.theme.FinanceSpacing
import com.financetracker.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FinancePage(
    title: String,
    onBack: (() -> Unit)? = null,
    backEnabled: Boolean = true,
    scrollState: ScrollState = rememberScrollState(),
    floatingAction: (@Composable () -> Unit)? = null,
    leadingAction: (@Composable () -> Unit)? = null,
    trailingAction: (@Composable () -> Unit)? = null,
    centerTitle: Boolean = onBack == null && leadingAction != null,
    refreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val hasLeftAction = onBack != null || leadingAction != null
    val centeredTitle = onBack == null && centerTitle
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.imePadding(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().padding(
                            start = if (hasLeftAction) FinanceSpacing.small else FinanceSpacing.medium,
                            end = if (trailingAction != null) FinanceSpacing.small else FinanceSpacing.medium,
                            top = FinanceSpacing.small,
                            bottom = FinanceSpacing.small,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        when {
                            onBack != null -> IconButton(onClick = onBack, enabled = backEnabled) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                            }
                            leadingAction != null -> leadingAction()
                            centeredTitle -> Spacer(Modifier.size(48.dp))
                        }
                        Text(
                            title,
                            Modifier.weight(1f).semantics { heading() },
                            style = if (centeredTitle) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                            textAlign = if (centeredTitle) TextAlign.Center else TextAlign.Start,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        when {
                            trailingAction != null -> trailingAction()
                            centeredTitle -> Spacer(Modifier.size(48.dp))
                        }
                    }
                    val scrollColumn: @Composable () -> Unit = {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(scrollState).padding(
                                start = FinanceSpacing.medium, end = FinanceSpacing.medium,
                                top = FinanceSpacing.small, bottom = if (floatingAction == null) 24.dp else 88.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(FinanceSpacing.medium),
                            content = content,
                        )
                    }
                    if (onRefresh != null) {
                        PullToRefreshBox(
                            isRefreshing = refreshing,
                            onRefresh = onRefresh,
                            modifier = Modifier.fillMaxWidth().weight(1f),
                        ) {
                            scrollColumn()
                        }
                    } else {
                        Box(Modifier.fillMaxWidth().weight(1f)) {
                            scrollColumn()
                        }
                    }
                }
                if (floatingAction != null) {
                    Box(Modifier.align(Alignment.BottomEnd).padding(FinanceSpacing.medium)) { floatingAction() }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FinanceSheet(
    title: String,
    onDismiss: () -> Unit,
    action: String? = null,
    onSubmit: () -> Unit = {},
    enabled: Boolean = true,
    busy: Boolean = false,
    error: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val currentlyBusy = rememberUpdatedState(busy)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !currentlyBusy.value },
    )
    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        sheetState = sheetState,
        sheetMaxWidth = 600.dp,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Text(title, Modifier.padding(horizontal = 24.dp).semantics { heading() },
            style = MaterialTheme.typography.titleLarge)
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(FinanceSpacing.small),
        ) {
            content()
            error?.let { FinanceMessage(it, error = true) }
        }
        if (action != null) {
            HorizontalDivider()
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.planning_cancel)) }
                Button(onClick = onSubmit, enabled = enabled && !busy, shape = MaterialTheme.shapes.small) {
                    Text(if (busy) stringResource(R.string.planning_saving) else action)
                }
            }
        }
    }
}

/** Single entry displayed inside a top-right [FinanceOverflowMenu]. */
internal data class FinanceMenuAction(
    val label: String,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/** Reusable 3-dot overflow menu button anchored in the top-right header slot. */
@Composable
internal fun FinanceOverflowMenu(actions: List<FinanceMenuAction>) {
    if (actions.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = stringResource(R.string.more_options),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = { Text(action.label) },
                    enabled = action.enabled,
                    onClick = {
                        expanded = false
                        action.onClick()
                    },
                )
            }
        }
    }
}

@Composable
internal fun FinanceMessage(message: String, error: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (error) colors.errorContainer else colors.secondaryContainer,
    ) {
        Text(message, Modifier.fillMaxWidth().padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
            color = if (error) colors.onErrorContainer else colors.onSecondaryContainer,
            style = MaterialTheme.typography.bodyMedium)
    }
}
