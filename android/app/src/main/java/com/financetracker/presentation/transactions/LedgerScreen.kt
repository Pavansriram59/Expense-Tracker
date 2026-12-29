package com.financetracker.presentation.transactions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.accounts.formatMinorUnits
import com.financetracker.domain.transactions.LedgerKind
import com.financetracker.domain.transactions.LocalTransactionChange
import com.financetracker.domain.transactions.Posting
import com.financetracker.domain.transactions.TransactionSyncState
import com.financetracker.presentation.components.FinanceAmount
import com.financetracker.presentation.components.FinanceBadge
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceEmptyState
import com.financetracker.presentation.components.FinanceGlyph
import com.financetracker.presentation.components.FinanceLoadingState
import com.financetracker.presentation.components.FinanceMessage
import com.financetracker.presentation.components.FinancePage
import com.financetracker.presentation.components.FinanceSheet
import com.financetracker.presentation.components.FinanceSkeleton
import com.financetracker.presentation.screens.FinanceScreen
import com.financetracker.presentation.screens.SettingsLink
import com.financetracker.presentation.theme.financeColors
import com.financetracker.presentation.theme.FinanceSpacing
import com.financetracker.R
import java.util.Locale

@Composable
internal fun PendingReviewPreview(model: LedgerViewModel, session: AccountSession?) {
    if (session == null) return
    key(session.owner) {
        val feed = remember(session.owner) { model.observePendingPreview(session.owner) }
        val page by feed.collectAsStateWithLifecycle(initialValue = null)
        var fresh by remember(session) { mutableStateOf<Boolean?>(null) }
        LaunchedEffect(session) { fresh = model.refreshPendingPreview(session) }
        val snapshot = page
        when {
            snapshot == null && fresh == false -> Text("Could not refresh the review queue.")
            snapshot == null -> Unit
            snapshot.items.isEmpty() && fresh == true -> FinanceBadge("Nothing waiting for review")
            snapshot.items.isNotEmpty() -> {
                val suffix = if (snapshot.hasMore) "+" else ""
                val label = if (fresh == true) "to review" else "in saved review queue"
                FinanceBadge("${snapshot.items.size}$suffix $label", financeColors.warning)
            }
        }
    }
}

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
    var adding by remember { mutableStateOf(false) }
    val back = when {
        panel != LedgerPanel.List -> model::closePanel
        pending -> onBack
        else -> null
    }
    val canAdd = state.signedIn && !pending && state.pending == pending && panel == LedgerPanel.List
    val listScroll = rememberScrollState()
    val scroll = if (panel == LedgerPanel.List) listScroll else key(panel) { rememberScrollState() }
    FinancePage(
        title = ledgerTitle(pending, panel), onBack = back, backEnabled = !state.busy, scrollState = scroll,
        floatingAction = if (canAdd && !state.busy) ({
            ExtendedFloatingActionButton(onClick = { model.create(LedgerKind.EXPENSE) },
                icon = { Icon(Icons.Default.Add, null) }, text = { Text("Add expense") })
        }) else null,
    ) {
        state.error?.let { FinanceMessage(it, error = true) }
        state.notice?.let { FinanceMessage(it) }
        if (state.busy) FinanceLoadingState("Working…")
        when {
            !state.signedIn -> {
                Text("Sign in to view your financial records and resume saved changes.")
                TextButton(onClick = onAccounts) { Text("Go to Accounts") }
            }
            state.pending != pending || (state.refreshing && !state.loaded && panel == LedgerPanel.List) ->
                FinanceSkeleton("Loading transactions…")
            panel is LedgerPanel.Editor -> LedgerEditor(state, panel, model)
            panel is LedgerPanel.Details -> PostingDetails(state, panel.posting, model, onSplit)
            else -> LedgerList(state, model, onPending) { adding = true }
        }
    }
    if (adding && canAdd) AddTransactionSheet({ adding = false }) {
        adding = false
        model.create(it)
    }
}

private fun ledgerTitle(pending: Boolean, panel: LedgerPanel): String = when (panel) {
    LedgerPanel.List -> if (pending) "Pending Transactions" else "Transactions"
    is LedgerPanel.Details -> "Transaction details"
    is LedgerPanel.Editor -> when {
        panel.candidate != null -> "Review imported payment"
        panel.posting != null -> "Edit transaction"
        else -> when (panel.draft.kind) {
            LedgerKind.INCOME -> "Add income"
            LedgerKind.EXPENSE -> "Add expense"
            LedgerKind.TRANSFER -> "Transfer money"
        }
    }
}

@Composable
private fun LedgerList(state: LedgerState, model: LedgerViewModel, onPending: () -> Unit, onOtherAdd: () -> Unit) {
    FlowRow {
        TextButton(onClick = model::reload, enabled = !state.busy && !state.refreshing) {
            Text(if (state.refreshing) "Refreshing…" else "Refresh")
        }
        if (state.pending) TextButton(onClick = model::importSms, enabled = !state.busy) { Text("Import SMS") }
        else {
            TextButton(onClick = onPending, enabled = !state.busy) { Text("Pending Transactions") }
            TextButton(onClick = onOtherAdd, enabled = !state.busy) { Text("Add income or transfer") }
        }
    }
    if (!state.pending) {
        LedgerFilters(state, model::applyFilter)
        state.localChanges.forEach { LocalChangeCard(state, it, model) }
        val pendingIds = state.localChanges.mapNotNull { it.serverId }.toSet()
        state.postings.filterNot { it.id in pendingIds }.forEach { posting ->
            FinanceCard(onClick = { model.details(posting) }, enabled = !state.busy) {
                PostingSummary(state, posting)
            }
        }
    } else {
        LedgerSelect(
            label = "Review state", selected = state.status, enabled = !state.busy,
            options = listOf("PENDING", "CONFIRMED", "REJECTED", "DUPLICATE").map { it to it.lowercase() },
            onSelect = model::selectStatus,
        )
        state.candidates.forEach { candidate ->
            FinanceCard(onClick = { model.openCandidate(candidate) }, enabled = !state.busy) {
                Text(candidate.draft.description.ifBlank { "Imported transaction" }, style = MaterialTheme.typography.titleMedium)
                FinanceAmount("Original amount", "${candidate.originalCurrency} ${candidate.originalAmount}")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SourceBadges(candidate.sources)
                    FinanceBadge(candidate.status.lowercase().replaceFirstChar(Char::uppercaseChar),
                        if (candidate.status == "PENDING") financeColors.warning else MaterialTheme.colorScheme.onSurfaceVariant)
                }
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
        FinanceBadge(change.state.label, financeColors.warning)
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
    FinanceScreen(R.string.synchronization, onBack) {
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
private fun AddTransactionSheet(onDismiss: () -> Unit, onCreate: (LedgerKind) -> Unit) {
    FinanceSheet("Add transaction", onDismiss) {
        SettingsLink("Add income", "Record money received.") { onCreate(LedgerKind.INCOME) }
        SettingsLink("Transfer money", "Move money between accounts.") { onCreate(LedgerKind.TRANSFER) }
    }
}

@Composable
internal fun PostingSummary(state: LedgerState, posting: Posting) {
    val from = state.accounts.firstOrNull { it.id == posting.accountId }?.name ?: "Account"
    val to = state.accounts.firstOrNull { it.id == posting.destinationId }?.name ?: "Destination account"
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        FinanceGlyph { Icon(categoryIcon(posting), contentDescription = null) }
        Column(Modifier.weight(1f)) {
            Text(posting.description ?: posting.kind.label, style = MaterialTheme.typography.titleMedium)
            val account = if (posting.kind == LedgerKind.TRANSFER) "$from → $to" else from
            Text(listOfNotNull(posting.category, account, posting.date.take(10)).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val accent = when (posting.kind) {
        LedgerKind.INCOME -> financeColors.income
        LedgerKind.EXPENSE -> financeColors.expense
        LedgerKind.TRANSFER -> financeColors.settlement
    }
    FinanceAmount(posting.kind.label, "${posting.currency} ${formatMinorUnits(posting.amountMinor)}", accent)
    SourceBadges(posting.sources.ifEmpty { listOf("MANUAL") })
    if (posting.voided) FinanceBadge("Voided", financeColors.warning)
}

private fun categoryIcon(posting: Posting): ImageVector = when (posting.category?.trim()?.lowercase(Locale.ROOT)) {
    "groceries", "shopping" -> Icons.Default.ShoppingCart
    "housing", "rent", "utilities" -> Icons.Default.Home
    "travel", "transport", "fuel" -> Icons.Default.Place
    "health", "healthcare" -> Icons.Default.Favorite
    "bills", "subscriptions" -> Icons.Default.DateRange
    else -> when (posting.kind) {
        LedgerKind.INCOME -> Icons.Default.Add
        LedgerKind.EXPENSE -> Icons.Default.Star
        LedgerKind.TRANSFER -> Icons.Default.ArrowDropDown
    }
}

@Composable
private fun PostingDetails(state: LedgerState, posting: Posting, model: LedgerViewModel, onSplit: (String) -> Unit) {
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
        if (posting.kind == LedgerKind.EXPENSE) {
            FinanceCard {
                Text("Was this expense shared with friends?", style = MaterialTheme.typography.titleMedium)
                Text("Your share counts as spending. Friends’ shares are tracked separately until they pay you back.")
                OutlinedButton(onClick = { onSplit(posting.id) }, enabled = !state.busy) { Text("Open split") }
            }
        }
        FlowRow {
            TextButton(onClick = { model.edit(posting) }, enabled = !state.busy) { Text("Edit transaction") }
            TextButton(onClick = { confirmVoid = true }, enabled = !state.busy) { Text("Void transaction") }
        }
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
