package com.financetracker.presentation.transactions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.domain.accounts.formatMinorUnits
import com.financetracker.domain.transactions.LedgerKind
import com.financetracker.domain.transactions.Posting
import com.financetracker.domain.transactions.LocalTransactionChange
import com.financetracker.domain.transactions.TransactionSyncState
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceEmptyState
import com.financetracker.presentation.components.FinanceLoadingState
import com.financetracker.presentation.theme.FinanceSpacing

@Composable
internal fun LedgerRoute(
    model: LedgerViewModel, pending: Boolean, onPending: () -> Unit, onAccounts: () -> Unit, onBack: () -> Unit,
    onSplit: (String) -> Unit,
) {
    LaunchedEffect(pending) { model.showQueue(pending) }
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.splitTarget, state.busy) {
        if (!state.busy) state.splitTarget?.let { id ->
            model.consumeSplitTarget()
            onSplit(id)
        }
    }
    val panel = if (state.pending == pending) state.panel else LedgerPanel.List
    BackHandler(panel != LedgerPanel.List, onBack = model::closePanel)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 680.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(FinanceSpacing.large),
            verticalArrangement = Arrangement.spacedBy(FinanceSpacing.medium),
        ) {
            LedgerHeading(pending, panel, state.busy, model::closePanel, onBack)
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            state.notice?.let { Text(it) }
            if (state.busy) FinanceLoadingState("Working…")
            when {
                !state.signedIn -> {
                    Text("Sign in to view your financial records and resume saved changes.")
                    TextButton(onClick = onAccounts) { Text("Go to Accounts") }
                }
                state.pending != pending -> Unit
                panel is LedgerPanel.Editor -> LedgerEditor(state, panel, model)
                panel is LedgerPanel.Details -> PostingDetails(state, panel.posting, model)
                else -> LedgerList(state, model, onPending)
            }
        }
    }
}

@Composable
private fun LedgerHeading(
    pending: Boolean, panel: LedgerPanel, busy: Boolean, onClose: () -> Unit, onBack: () -> Unit,
) {
    if (panel != LedgerPanel.List || pending) {
        TextButton(onClick = if (panel != LedgerPanel.List) onClose else onBack, enabled = !busy) { Text("Back") }
    }
    val title = when (panel) {
        LedgerPanel.List -> if (pending) "Pending Transactions" else "Transactions"
        is LedgerPanel.Details -> "Transaction details"
        is LedgerPanel.Editor -> when {
            panel.candidate != null -> "Review candidate"
            panel.posting != null -> "Edit transaction"
            else -> when (panel.draft.kind) {
                LedgerKind.INCOME -> "Add income"
                LedgerKind.EXPENSE -> "Add expense"
                LedgerKind.TRANSFER -> "Transfer money"
            }
        }
    }
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
}

@Composable
private fun LedgerList(state: LedgerState, model: LedgerViewModel, onPending: () -> Unit) {
    TextButton(onClick = model::reload, enabled = !state.busy && !state.refreshing) {
        Text(if (state.refreshing) "Refreshing…" else "Refresh")
    }
    if (!state.pending) {
        LedgerActions(state.busy, model::create, onPending)
        state.localChanges.forEach { LocalChangeCard(state, it, model) }
        LedgerFilters(state, model::applyFilter)
        val pendingIds = state.localChanges.mapNotNull { it.serverId }.toSet()
        state.postings.filterNot { it.id in pendingIds }.forEach { posting ->
            FinanceCard {
                PostingSummary(state, posting)
                Text(TransactionSyncState.SYNCHRONIZED.label)
                TextButton(onClick = { model.details(posting) }, enabled = !state.busy) { Text("View transaction") }
            }
        }
    } else {
        TextButton(onClick = model::importSms, enabled = !state.busy) { Text("Import SMS") }
        LedgerSelect(
            label = "Review state", selected = state.status, enabled = !state.busy,
            options = listOf("PENDING", "CONFIRMED", "REJECTED", "DUPLICATE").map { it to it.lowercase() },
            onSelect = model::selectStatus,
        )
        state.candidates.forEach { candidate ->
            FinanceCard {
                Text(candidate.draft.description.ifBlank { "Imported transaction" }, style = MaterialTheme.typography.titleMedium)
                SourceBadges(candidate.sources)
                Text("${candidate.draft.currency} ${candidate.draft.amount} · ${candidate.status.lowercase()}")
                TextButton(onClick = { model.openCandidate(candidate) }, enabled = !state.busy) { Text("Review details") }
            }
        }
    }
    val empty = if (state.pending) state.candidates.isEmpty() else state.postings.isEmpty() && state.localChanges.isEmpty()
    if (state.loaded && empty && !state.busy) {
        FinanceEmptyState(
            if (state.pending) "Nothing to review" else "No transactions found",
            if (state.pending) "No candidates in the selected review state." else "Add a transaction or change the filters.",
        )
    }
    if (state.page > 1 || state.hasMore) {
        Row(horizontalArrangement = Arrangement.spacedBy(FinanceSpacing.small)) {
            TextButton(onClick = { model.page(-1) }, enabled = !state.busy && state.page > 1) { Text("Previous") }
            TextButton(onClick = { model.page(1) }, enabled = !state.busy && state.hasMore) { Text("Next") }
        }
    }
}

@Composable
private fun LocalChangeCard(state: LedgerState, change: LocalTransactionChange, model: LedgerViewModel) {
    var confirmDiscard by remember(change.headKey) { mutableStateOf(false) }
    FinanceCard {
        PostingSummary(state, change.posting)
        Text(change.state.label)
        change.errorCode?.let { Text(syncError(it), color = MaterialTheme.colorScheme.error) }
        if (change.queuedCount > 1) Text("${change.queuedCount} saved changes")
        when (change.state) {
            TransactionSyncState.FAILED -> {
                TextButton(onClick = { model.retry(change) }, enabled = !state.busy) { Text("Retry") }
                TextButton(onClick = { model.correctFailed(change) }, enabled = !state.busy) { Text("Correct draft") }
            }
            TransactionSyncState.CONFLICT -> {
                if (change.serverId != null && change.errorCode == "VERSION_CONFLICT") {
                    TextButton(onClick = { model.reviewConflict(change) }, enabled = !state.busy) { Text("Review conflict") }
                }
            }
            else -> TextButton(onClick = { model.edit(change.posting) }, enabled = !state.busy) { Text("Edit saved draft") }
        }
        if (change.state == TransactionSyncState.FAILED || change.state == TransactionSyncState.CONFLICT) {
            TextButton(onClick = { confirmDiscard = true }, enabled = !state.busy) { Text("Discard local changes") }
        }
    }
    if (confirmDiscard) LedgerConfirmation(
        "Discard saved changes?", "This removes all unsynchronized changes for this transaction from this device.",
        { confirmDiscard = false }, { confirmDiscard = false; model.discard(change) },
    )
}

private fun syncError(code: String): String = when (code) {
    "VERSION_CONFLICT" -> "This transaction changed on the server. Review before applying your saved draft."
    "NOT_EDITABLE", "TRANSACTION_NOT_FOUND" -> "The server transaction is no longer editable."
    "SPLIT_PAYMENT_LOCKED" -> "The amount, account and date of a split payment cannot change."
    "INSUFFICIENT_FUNDS" -> "The source account has insufficient funds."
    "ACCOUNT_ARCHIVED", "ACCOUNT_NOT_FOUND" -> "A selected account is no longer available."
    "CURRENCY_MISMATCH" -> "The transaction and account currencies must match."
    "POTENTIAL_DUPLICATE" -> "The payment may match a recurring occurrence. Review it before posting."
    "IDEMPOTENCY_CONFLICT" -> "The server already used this request key. This draft was not resubmitted."
    else -> "The transaction could not synchronize. Your draft is still saved on this device."
}

/** Uses the existing synchronization destination to summarize the durable transaction queue. */
@Composable
internal fun TransactionSyncStatus(state: LedgerState, openTransactions: () -> Unit, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(FinanceSpacing.large),
        verticalArrangement = Arrangement.spacedBy(FinanceSpacing.medium),
    ) {
        TextButton(onClick = onBack) { Text("Back") }
        Text("Synchronization", style = MaterialTheme.typography.headlineMedium)
        FinanceCard {
            when {
                !state.signedIn -> Text("Paused. Sign in to synchronize your saved changes.")
                state.localChanges.isEmpty() -> Text("No transactions waiting to sync.")
                else -> state.localChanges.groupingBy { it.state }.eachCount().forEach { (status, count) ->
                    Text("${status.label}: $count")
                }
            }
            TextButton(onClick = openTransactions) { Text("Open transactions") }
        }
    }
}

@Composable
private fun LedgerActions(busy: Boolean, onCreate: (LedgerKind) -> Unit, onPending: () -> Unit) {
    Row {
        TextButton(onClick = { onCreate(LedgerKind.INCOME) }, enabled = !busy) { Text("Add income") }
        TextButton(onClick = { onCreate(LedgerKind.EXPENSE) }, enabled = !busy) { Text("Add expense") }
    }
    Row {
        TextButton(onClick = { onCreate(LedgerKind.TRANSFER) }, enabled = !busy) { Text("Transfer") }
        TextButton(onClick = onPending, enabled = !busy) { Text("Pending Transactions") }
    }
}

@Composable
internal fun PostingSummary(state: LedgerState, posting: Posting) {
    val from = state.accounts.firstOrNull { it.id == posting.accountId }?.name ?: "Account"
    val to = state.accounts.firstOrNull { it.id == posting.destinationId }?.name ?: "Destination account"
    Text(posting.description ?: posting.kind.label, style = MaterialTheme.typography.titleMedium)
    Text("${posting.kind.label} · ${posting.currency} ${formatMinorUnits(posting.amountMinor)}")
    Text(if (posting.kind == LedgerKind.TRANSFER) "$from → $to" else from)
    posting.category?.let { Text(it) }
    SourceBadges(posting.sources)
    if (posting.voided) Text("Voided")
}

@Composable
private fun PostingDetails(state: LedgerState, posting: Posting, model: LedgerViewModel) {
    var confirmVoid by remember(posting.id) { mutableStateOf(false) }
    FinanceCard {
        PostingSummary(state, posting)
        Text(posting.date)
        posting.method?.let { Text("Payment method: $it") }
        posting.notes?.let { Text(it) }
        if (posting.originalMinor != posting.amountMinor) {
            Text("Original amount: ${posting.currency} ${formatMinorUnits(posting.originalMinor)}")
        }
    }
    if (!posting.voided) {
        TextButton(onClick = { model.edit(posting) }, enabled = !state.busy) { Text("Edit transaction") }
        TextButton(onClick = { confirmVoid = true }, enabled = !state.busy) { Text("Void transaction") }
    }
    if (confirmVoid) LedgerConfirmation(
        "Void transaction?", "The balance impact will be reversed. History will remain visible.",
        { confirmVoid = false }, { confirmVoid = false; model.void(posting) },
    )
}

internal val LedgerKind.label: String
    get() = when (this) {
        LedgerKind.INCOME -> "Income"
        LedgerKind.EXPENSE -> "Expense"
        LedgerKind.TRANSFER -> "Transfer"
    }
