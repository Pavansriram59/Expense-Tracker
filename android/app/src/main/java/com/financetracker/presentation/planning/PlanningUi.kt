package com.financetracker.presentation.planning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.financetracker.R
import com.financetracker.presentation.components.FinanceEmptyState
import com.financetracker.presentation.components.FinanceErrorState
import com.financetracker.presentation.components.FinanceLoadingState
import java.time.YearMonth
import java.time.ZoneOffset

internal fun currentMonth(): String = YearMonth.now(ZoneOffset.UTC).toString()

@Composable
internal fun PlanningStatus(state: PlanningState, onRetry: () -> Unit, onAccounts: () -> Unit) {
    when {
        !state.signedIn -> FinanceErrorState(
            stringResource(R.string.planning_sign_in), stringResource(R.string.planning_sign_in_hint),
            stringResource(R.string.accounts), onAccounts,
        )
        state.loading -> FinanceLoadingState(stringResource(R.string.planning_loading))
        state.readError != null -> FinanceErrorState(
            stringResource(if (state.snapshot == null) R.string.planning_unavailable else R.string.planning_cached),
            state.readError, stringResource(R.string.planning_retry), onRetry,
        )
    }
    if (state.saved) Text(stringResource(R.string.planning_saved), color = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun PlanningEmpty(title: String) {
    FinanceEmptyState(title, stringResource(R.string.planning_no_entries))
}

@Composable
internal fun PlanningEditor(
    title: String, state: PlanningState, onDismiss: () -> Unit, onSave: () -> Unit,
    action: String = stringResource(R.string.planning_save), validation: String? = null,
    content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!state.saving) onDismiss() },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                content()
                (validation ?: state.writeError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = !state.saving) {
                Text(if (state.saving) stringResource(R.string.planning_saving) else action)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !state.saving) { Text(stringResource(R.string.planning_cancel)) }
        },
    )
}
