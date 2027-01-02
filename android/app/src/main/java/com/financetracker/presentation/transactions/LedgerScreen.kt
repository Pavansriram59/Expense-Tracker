package com.financetracker.presentation.transactions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.accounts.formatMinorUnits
import com.financetracker.domain.transactions.LedgerFilter
import com.financetracker.domain.transactions.LedgerKind
import com.financetracker.domain.transactions.LocalTransactionChange
import com.financetracker.domain.transactions.Posting
import com.financetracker.domain.transactions.TransactionSyncState
import com.financetracker.domain.transactions.formatCompactTransactionDateTime
import com.financetracker.domain.transactions.formatTransactionDateTime
import com.financetracker.presentation.components.ExpenseArrowIcon
import com.financetracker.presentation.components.FilterFunnelIcon
import com.financetracker.presentation.components.FinanceAmount
import com.financetracker.presentation.components.FinanceBadge
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceEmptyState
import com.financetracker.presentation.components.FinanceLoadingState
import com.financetracker.presentation.components.FinanceMenuAction
import com.financetracker.presentation.ingestion.rememberSmsPermissionRequester
import com.financetracker.presentation.components.FinanceMessage
import com.financetracker.presentation.components.FinanceOverflowMenu
import com.financetracker.presentation.components.FinancePage
import com.financetracker.presentation.components.FinanceSheet
import com.financetracker.presentation.components.FinanceSkeleton
import com.financetracker.presentation.components.IncomeArrowIcon
import com.financetracker.presentation.screens.ProfileHeaderButton
import com.financetracker.presentation.screens.shouldShowTopBarProfile
import com.financetracker.presentation.components.SplitBranchIcon
import com.financetracker.presentation.components.TransferArrowIcon
import com.financetracker.presentation.components.formatCurrencyAmount
import com.financetracker.presentation.screens.FinanceScreen
import com.financetracker.presentation.screens.SettingsLink
import com.financetracker.presentation.theme.financeColors
import com.financetracker.presentation.theme.FinanceSpacing
import com.financetracker.R
import kotlinx.coroutines.delay

/** Compact count-only pill badge for the Dashboard Activity & Insights Import review row. */
@Composable
internal fun PendingReviewCountBadge(model: LedgerViewModel, session: AccountSession?) {
    if (session == null) return
    key(session.owner) {
        val feed = remember(session.owner) { model.observePendingPreview(session.owner) }
        val page by feed.collectAsStateWithLifecycle(initialValue = null)
        LaunchedEffect(session) { model.refreshPendingPreview(session) }
        val snapshot = page
        if (snapshot != null && snapshot.items.isNotEmpty()) {
            val suffix = if (snapshot.hasMore) "+" else ""
            FinanceBadge("${snapshot.items.size}$suffix", financeColors.warning)
        }
    }
}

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

/** Dedicated manual entry screen opened from Dashboard's "+ Add" shortcut, returning on back/save. */
@Composable
internal fun ManualTransactionRoute(
    model: LedgerViewModel,
    onAccounts: () -> Unit,
    onBack: () -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    var initialized by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        model.create(LedgerKind.EXPENSE)
        initialized = true
    }
    LaunchedEffect(initialized, state.panel, state.notice, state.busy) {
        if (initialized && !state.busy && state.panel == LedgerPanel.List && state.notice != null) {
            onBack()
        }
    }
    val back = {
        model.closePanel()
        onBack()
    }
    BackHandler(onBack = back)
    val panel = state.panel as? LedgerPanel.Editor
    FinancePage(
        title = ledgerTitle(false, panel ?: LedgerPanel.List),
        onBack = back,
        backEnabled = !state.busy,
    ) {
        state.error?.let { FinanceMessage(it, error = true) }
        if (state.busy) FinanceLoadingState("Working…")
        when {
            !state.signedIn -> {
                Text("Sign in to add transactions.")
                TextButton(onClick = onAccounts) { Text("Go to Accounts") }
            }
            panel != null -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(LedgerKind.EXPENSE, LedgerKind.INCOME, LedgerKind.TRANSFER).forEach { kind ->
                        androidx.compose.material3.FilterChip(
                            selected = panel.draft.kind == kind,
                            enabled = !state.busy,
                            onClick = { if (panel.draft.kind != kind) model.create(kind) },
                            label = { Text(kind.label) },
                        )
                    }
                }
                LedgerEditor(state, panel, model)
            }
        }
    }
}

@Composable
internal fun LedgerRoute(
    model: LedgerViewModel,
    pending: Boolean,
    onPending: () -> Unit,
    onAccounts: () -> Unit,
    onBack: (() -> Unit)?,
    onSplit: (String) -> Unit,
    onProfile: (() -> Unit)? = null,
) {
    LaunchedEffect(pending) { if (pending) model.showQueue(true) }
    val state by model.state.collectAsStateWithLifecycle()
    val smsPermissions = rememberSmsPermissionRequester(
        onPermissionGranted = model::importSms,
        onDenied = model::showSmsNotice,
    )
    LaunchedEffect(state.splitTarget, state.busy) {
        if (!state.busy) state.splitTarget?.let { id ->
            model.consumeSplitTarget()
            onSplit(id)
        }
    }
    val panel = state.panel
    BackHandler(panel != LedgerPanel.List, onBack = model::closePanel)
    var adding by remember { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }
    var confirmDeletePosting by remember { mutableStateOf<Posting?>(null) }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var categoryTarget by remember { mutableStateOf<Posting?>(null) }
    val notice = state.notice
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(NoticeAutoDismissMs)
            model.clearNotice()
        }
    }
    val back = when {
        panel != LedgerPanel.List -> model::closePanel
        else -> onBack
    }
    val canAdd = state.signedIn && !state.pending && panel == LedgerPanel.List
    val listScroll = rememberScrollState()
    val scroll = if (panel == LedgerPanel.List) listScroll else key(panel) { rememberScrollState() }
    val hasActiveFilter = state.filter != LedgerFilter()
    val editLabel = stringResource(R.string.edit_transaction)
    val deleteLabel = stringResource(R.string.delete_transaction)
    val menuActions = when {
        !state.signedIn -> emptyList()
        panel is LedgerPanel.Details && !panel.posting.voided -> listOf(
            FinanceMenuAction(
                label = editLabel,
                enabled = !state.busy,
                onClick = { model.edit(panel.posting) },
            ),
            FinanceMenuAction(
                label = deleteLabel,
                enabled = !state.busy,
                onClick = { confirmDeletePosting = panel.posting },
            ),
        )
        panel == LedgerPanel.List -> buildList {
            add(
                FinanceMenuAction(
                    label = if (state.refreshing) "Refreshing…" else "Refresh",
                    enabled = !state.busy && !state.refreshing,
                    onClick = model::reload,
                ),
            )
            if (state.pending) {
                add(
                    FinanceMenuAction(
                        label = "Import SMS",
                        enabled = !state.busy && !state.smsScanning,
                        onClick = smsPermissions::request,
                    ),
                )
            } else {
                add(
                    FinanceMenuAction(
                        label = "Add income or transfer",
                        enabled = !state.busy,
                        onClick = { adding = true },
                    ),
                )
            }
            add(
                FinanceMenuAction(
                    label = "Delete all transactions",
                    enabled = !state.busy,
                    onClick = { confirmDeleteAll = true },
                ),
            )
        }
        else -> emptyList()
    }
    val isPendingList = state.pending && panel == LedgerPanel.List
    val showProfile = onProfile != null && shouldShowTopBarProfile(
        hasBack = back != null,
        inDetailOrEditor = panel != LedgerPanel.List,
    )
    FinancePage(
        title = ledgerTitle(false, panel),
        onBack = back,
        backEnabled = !state.busy,
        scrollState = scroll,
        trailingAction = when {
            isPendingList && state.signedIn -> ({
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    ImportSmsHeaderPill(enabled = !state.busy && !state.smsScanning, onClick = smsPermissions::request)
                    IconButton(onClick = model::reload, enabled = !state.busy && !state.refreshing) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.pending_refresh),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (showProfile && onProfile != null) ProfileHeaderButton(onClick = onProfile)
                }
            })
            menuActions.isNotEmpty() || showProfile -> ({
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (menuActions.isNotEmpty()) {
                        if (!state.pending && panel == LedgerPanel.List) {
                            IconButton(onClick = { showFilters = true }, enabled = !state.busy) {
                                Box {
                                    Icon(
                                        imageVector = FilterFunnelIcon,
                                        contentDescription = stringResource(R.string.filter_transactions),
                                        tint = if (hasActiveFilter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (hasActiveFilter) {
                                        Box(
                                            Modifier
                                                .size(8.dp)
                                                .align(Alignment.TopEnd)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary),
                                        )
                                    }
                                }
                            }
                        }
                        FinanceOverflowMenu(menuActions)
                    }
                    if (showProfile && onProfile != null) ProfileHeaderButton(onClick = onProfile)
                }
            })
            else -> null
        },
        floatingAction = if (canAdd && !state.busy) ({
            ExtendedFloatingActionButton(onClick = { model.create(LedgerKind.EXPENSE) },
                icon = { Icon(Icons.Default.Add, null) }, text = { Text("Add expense") })
        }) else null,
    ) {
        state.error?.let { FinanceMessage(it, error = true) }
        state.notice?.let { message ->
            val dismissLabel = stringResource(R.string.dismiss_notice_cd)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = dismissLabel) { model.clearNotice() },
            ) {
                FinanceMessage(message)
            }
        }
        if (state.busy) FinanceLoadingState("Working…")
        when {
            !state.signedIn -> {
                Text("Sign in to view your financial records and resume saved changes.")
                TextButton(onClick = onAccounts) { Text("Go to Accounts") }
            }
            state.refreshing && !state.loaded && panel == LedgerPanel.List ->
                FinanceSkeleton("Loading transactions…")
            panel is LedgerPanel.Editor -> LedgerEditor(state, panel, model)
            panel is LedgerPanel.Details -> PostingDetails(
                state = state,
                posting = panel.posting,
                onSplit = onSplit,
                onCategoryClick = if (!panel.posting.voided && panel.posting.kind != LedgerKind.TRANSFER) {
                    { categoryTarget = panel.posting }
                } else null,
            )
            else -> LedgerList(
                state = state,
                model = model,
                onCategoryClick = { posting -> categoryTarget = posting },
            )
        }
    }
    categoryTarget?.let { target ->
        CategoryPickerSheet(
            kind = target.kind,
            selectedCategory = target.category,
            onDismiss = { categoryTarget = null },
            onSelect = { chosen ->
                categoryTarget = null
                model.updateCategory(target, chosen.name)
            },
        )
    }
    confirmDeletePosting?.let { target ->
        LedgerConfirmation(
            title = stringResource(R.string.delete_transaction_title),
            message = stringResource(R.string.delete_transaction_message),
            onDismiss = { confirmDeletePosting = null },
            onConfirm = {
                confirmDeletePosting = null
                model.void(target)
            },
        )
    }
    if (confirmDeleteAll) {
        LedgerConfirmation(
            title = "Delete all transactions?",
            message = "This permanently deletes all transactions, pending review items, and split allocations, and resets account balances to their opening balances.",
            onDismiss = { confirmDeleteAll = false },
            onConfirm = {
                confirmDeleteAll = false
                model.deleteAll()
            },
        )
    }
    if (showFilters && canAdd) {
        LedgerFilterSheet(state, { showFilters = false }, model::applyFilter)
    }
    if (adding && canAdd) AddTransactionSheet({ adding = false }) {
        adding = false
        model.create(it)
    }
}

internal fun ledgerTitle(pending: Boolean, panel: LedgerPanel): String = when (panel) {
    LedgerPanel.List -> if (pending) "Pending" else "Transactions"
    is LedgerPanel.Details -> when (panel.posting.kind) {
        LedgerKind.EXPENSE -> "Debit transaction"
        LedgerKind.INCOME -> "Credit transaction"
        LedgerKind.TRANSFER -> "Transfer transaction"
    }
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
private fun LedgerSegmentedFilter(
    pendingSelected: Boolean,
    enabled: Boolean,
    pendingBadge: String?,
    onSelectConfirmed: () -> Unit,
    onSelectNeedsReview: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.7f)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SegmentedFilterTab(
                label = "Confirmed",
                badge = null,
                selected = !pendingSelected,
                enabled = enabled,
                isWarningBadge = false,
                modifier = Modifier.weight(1f),
                onClick = onSelectConfirmed,
            )
            SegmentedFilterTab(
                label = "Needs review",
                badge = pendingBadge,
                selected = pendingSelected,
                enabled = enabled,
                isWarningBadge = true,
                modifier = Modifier.weight(1f),
                onClick = onSelectNeedsReview,
            )
        }
    }
}

@Composable
private fun SegmentedFilterTab(
    label: String,
    badge: String?,
    selected: Boolean,
    enabled: Boolean,
    isWarningBadge: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    val bg = if (selected) colors.primary.copy(alpha = 0.14f) else Color.Transparent
    val fg = if (selected) colors.primary else colors.onSurfaceVariant

    Row(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(bg)
            .clickable(enabled = enabled, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = fg.copy(alpha = if (enabled) 1f else 0.5f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (badge != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (isWarningBadge) financeColors.warning.copy(alpha = 0.18f)
                        else colors.primary.copy(alpha = 0.15f),
                    )
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isWarningBadge) financeColors.warning else colors.primary,
                    maxLines = 1,
                )
            }
        }
    }
}

private const val NoticeAutoDismissMs = 3500L

@Composable
private fun LedgerList(
    state: LedgerState,
    model: LedgerViewModel,
    onCategoryClick: (Posting) -> Unit,
) {
    val owner = state.owner
    val pendingPreview = if (owner != null) {
        val feed = remember(owner) { model.observePendingPreview(owner) }
        val snapshot by feed.collectAsStateWithLifecycle(initialValue = null)
        snapshot
    } else null
    val pendingBadge = pendingPreview?.takeIf { it.items.isNotEmpty() }?.let {
        "${it.items.size}${if (it.hasMore) "+" else ""}"
    }
    LedgerSegmentedFilter(
        pendingSelected = state.pending,
        enabled = !state.busy,
        pendingBadge = pendingBadge,
        onSelectConfirmed = { model.showQueue(false) },
        onSelectNeedsReview = { model.showQueue(true) },
    )
    if (!state.pending) {
        state.localChanges.forEach { LocalChangeCard(state, it, model) }
        val pendingIds = state.localChanges.mapNotNull { it.serverId }.toSet()
        val visiblePostings = state.postings.filterNot { it.id in pendingIds }
        if (visiblePostings.isNotEmpty()) {
            FinanceCard {
                Column(Modifier.fillMaxWidth()) {
                    visiblePostings.forEachIndexed { index, posting ->
                        val canChangeCategory = !posting.voided && posting.kind != LedgerKind.TRANSFER
                        CompactTransactionRow(
                            posting = posting,
                            enabled = !state.busy,
                            onClick = { model.details(posting) },
                            onCategoryClick = if (canChangeCategory) ({ onCategoryClick(posting) }) else null,
                        )
                        if (index < visiblePostings.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                        }
                    }
                }
            }
        }
    } else {
        PendingReviewContent(
            selectedStatus = state.status,
            candidates = state.candidates,
            hasMore = state.hasMore,
            busy = state.busy,
            onSelectStatus = model::selectStatus,
            onOpenCandidate = model::openCandidate,
            onApprove = model::quickConfirm,
            onReject = model::reject,
        )
    }
    val empty = if (state.pending) state.candidates.isEmpty() else state.postings.isEmpty() && state.localChanges.isEmpty()
    if (state.loaded && empty && !state.busy) {
        FinanceEmptyState(
            if (state.pending) "Nothing needs review" else "No transactions found",
            if (state.pending) "Clean, unique imports post automatically. Ambiguous matches, refunds, and incomplete alerts appear here."
            else "Add a transaction or change the filters.",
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
        val label = posting.description?.takeIf(String::isNotBlank) ?: posting.kind.label
        CategoryGlyphBadge(kind = posting.kind, category = posting.category, labelForA11y = label)
        Column(Modifier.weight(1f)) {
            Text(posting.description ?: posting.kind.label, style = MaterialTheme.typography.titleMedium)
            val account = if (posting.kind == LedgerKind.TRANSFER) "$from → $to" else from
            Text(listOfNotNull(posting.category, account, formatTransactionDateTime(posting.date)).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val accent = when (posting.kind) {
        LedgerKind.INCOME -> financeColors.income
        LedgerKind.EXPENSE -> financeColors.expense
        LedgerKind.TRANSFER -> financeColors.settlement
    }
    FinanceAmount(posting.kind.label, formatCurrencyAmount(posting.currency, formatMinorUnits(posting.amountMinor)), accent)
    SourceBadges(posting.sources.ifEmpty { listOf("MANUAL") })
    if (posting.voided) FinanceBadge("Voided", financeColors.warning)
}

/**
 * Minimal scannable transaction row shared by Transactions and Dashboard Recent transactions.
 * Displays only category icon, payee name, directional type icon + amount, and short month/time.
 */
@Composable
internal fun CompactTransactionRow(
    posting: Posting,
    enabled: Boolean = true,
    onCategoryClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val accent = when (posting.kind) {
        LedgerKind.INCOME -> financeColors.income
        LedgerKind.EXPENSE -> financeColors.expense
        LedgerKind.TRANSFER -> financeColors.settlement
    }
    val typeIcon = when (posting.kind) {
        LedgerKind.INCOME -> IncomeArrowIcon
        LedgerKind.EXPENSE -> ExpenseArrowIcon
        LedgerKind.TRANSFER -> TransferArrowIcon
    }
    val payee = posting.description?.takeIf(String::isNotBlank)
        ?: posting.category?.takeIf(String::isNotBlank)
        ?: stringResource(R.string.transaction_fallback_title)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryGlyphBadge(
            kind = posting.kind,
            category = posting.category,
            labelForA11y = payee,
            onClick = onCategoryClick,
            enabled = enabled,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = payee,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (posting.personalAmountMinor != null) {
                    Icon(
                        imageVector = SplitBranchIcon,
                        contentDescription = "Split transaction",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
                if (posting.needsCheck) {
                    FinanceBadge("Check", financeColors.warning)
                }
            }
            posting.personalAmountMinor?.let { share ->
                Text(
                    text = "Your share: ${formatCurrencyAmount(posting.currency, formatMinorUnits(share))}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = typeIcon,
                    contentDescription = posting.kind.label,
                    tint = accent,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = formatCurrencyAmount(posting.currency, formatMinorUnits(posting.amountMinor)),
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    color = accent,
                    maxLines = 1,
                )
            }
            Text(
                text = formatCompactTransactionDateTime(posting.date),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PostingDetails(
    state: LedgerState,
    posting: Posting,
    onSplit: (String) -> Unit,
    onCategoryClick: (() -> Unit)? = null,
) {
    val accent = when (posting.kind) {
        LedgerKind.INCOME -> financeColors.income
        LedgerKind.EXPENSE -> financeColors.expense
        LedgerKind.TRANSFER -> financeColors.settlement
    }
    val typeIcon = when (posting.kind) {
        LedgerKind.INCOME -> IncomeArrowIcon
        LedgerKind.EXPENSE -> ExpenseArrowIcon
        LedgerKind.TRANSFER -> TransferArrowIcon
    }
    val payee = posting.description?.takeIf(String::isNotBlank)
        ?: posting.category?.takeIf(String::isNotBlank)
        ?: stringResource(R.string.transaction_fallback_title)
    val from = state.accounts.firstOrNull { it.id == posting.accountId }?.name
    val to = state.accounts.firstOrNull { it.id == posting.destinationId }?.name
    val accountLabel = when {
        posting.kind == LedgerKind.TRANSFER && from != null && to != null -> "$from → $to"
        from != null && !from.equals(payee, ignoreCase = true) -> from
        else -> null
    }
    val categoryLabel = posting.category?.takeIf { it.isNotBlank() && !it.equals(payee, ignoreCase = true) }

    FinanceCard {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CategoryGlyphBadge(
                kind = posting.kind,
                category = posting.category,
                labelForA11y = payee,
                onClick = onCategoryClick,
                enabled = !state.busy,
            )
            Text(
                text = payee,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (posting.voided) FinanceBadge("Voided", financeColors.warning)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = typeIcon,
                contentDescription = posting.kind.label,
                tint = accent,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = formatCurrencyAmount(posting.currency, formatMinorUnits(posting.amountMinor)),
                style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                color = accent,
            )
        }
        Text(
            text = formatTransactionDateTime(posting.date),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        posting.personalAmountMinor?.let { share ->
            Text(
                text = "Your share: ${formatCurrencyAmount(posting.currency, formatMinorUnits(share))}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (posting.kind != LedgerKind.TRANSFER) {
            val visual = categoryVisual(posting.kind, posting.category)
            val displayCategory = when {
                visual.needsCategory -> stringResource(R.string.category_uncategorized_label)
                categoryLabel != null -> categoryLabel
                !posting.category.isNullOrBlank() -> posting.category
                else -> stringResource(R.string.category_uncategorized_label)
            }
            Text(
                text = "Category: $displayCategory",
                style = MaterialTheme.typography.bodyMedium,
                color = if (visual.needsCategory) financeColors.expense else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = if (onCategoryClick != null && !state.busy) {
                    Modifier.clickable(onClick = onCategoryClick)
                } else Modifier,
            )
        }
        accountLabel?.let {
            Text("Account: $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        posting.method?.takeIf(String::isNotBlank)?.let {
            Text("Payment method: $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        posting.notes?.takeIf(String::isNotBlank)?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }
        if (posting.originalMinor != posting.amountMinor) {
            Text(
                "Original amount: ${formatCurrencyAmount(posting.currency, formatMinorUnits(posting.originalMinor))}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (!posting.voided && posting.kind == LedgerKind.EXPENSE) {
        FinanceCard {
            Text("Was this expense shared with friends?", style = MaterialTheme.typography.titleMedium)
            Text("Your share counts as spending. Friends’ shares are tracked separately until they pay you back.")
            OutlinedButton(onClick = { onSplit(posting.id) }, enabled = !state.busy) { Text("Open split") }
        }
    }
}

internal val LedgerKind.label: String
    get() = when (this) {
        LedgerKind.INCOME -> "Income"
        LedgerKind.EXPENSE -> "Expense"
        LedgerKind.TRANSFER -> "Transfer"
    }
