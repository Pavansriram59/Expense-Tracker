package com.financetracker.presentation.planning

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.financetracker.presentation.components.FinanceEmptyState
import com.financetracker.presentation.components.FinanceErrorState
import com.financetracker.presentation.components.FinanceLoadingState
import com.financetracker.presentation.components.FinanceSheet
import com.financetracker.presentation.components.FinanceSkeleton
import com.financetracker.domain.transactions.IstZone
import com.financetracker.R
import java.time.YearMonth

internal fun currentMonth(): String = YearMonth.now(IstZone).toString()

@Composable
internal fun PlanningStatus(state: PlanningState, onRetry: () -> Unit, onAccounts: () -> Unit) {
    when {
        !state.signedIn -> FinanceErrorState(
            stringResource(R.string.planning_sign_in), stringResource(R.string.planning_sign_in_hint),
            stringResource(R.string.accounts), onAccounts,
        )
        state.loading && state.snapshot == null -> FinanceSkeleton(stringResource(R.string.planning_loading))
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
    FinanceSheet(
        title = title, onDismiss = onDismiss, action = action, onSubmit = onSave,
        busy = state.saving, error = validation ?: state.writeError,
    ) { content() }
}
