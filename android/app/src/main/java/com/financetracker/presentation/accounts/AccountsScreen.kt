package com.financetracker.presentation.accounts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.R
import com.financetracker.domain.accounts.Account
import com.financetracker.domain.accounts.AccountDraft
import com.financetracker.domain.accounts.AccountType
import com.financetracker.domain.accounts.formatMinorUnits
import com.financetracker.presentation.components.ArchiveBoxIcon
import com.financetracker.presentation.components.BankAccountIcon
import com.financetracker.presentation.components.CashNoteIcon
import com.financetracker.presentation.components.CreditCardIcon
import com.financetracker.presentation.components.FinanceAmount
import com.financetracker.presentation.components.FinanceBadge
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceEmptyState
import com.financetracker.presentation.components.FinanceGlyph
import com.financetracker.presentation.components.FinanceMenuAction
import com.financetracker.presentation.components.FinanceMessage
import com.financetracker.presentation.components.FinanceOverflowMenu
import com.financetracker.presentation.components.FinancePage
import com.financetracker.presentation.components.FinanceSheet
import com.financetracker.presentation.components.FinanceSkeleton
import com.financetracker.presentation.components.WalletIcon
import com.financetracker.presentation.components.currencySymbol
import com.financetracker.presentation.components.formatCurrencyAmount
import com.financetracker.presentation.screens.accountTypeBrush
import com.financetracker.presentation.screens.accountTypeShortLabel
import com.financetracker.presentation.theme.financeColors

private fun accountTypeIcon(type: AccountType): ImageVector = when (type) {
    AccountType.BANK -> BankAccountIcon
    AccountType.CASH -> CashNoteIcon
    AccountType.CREDIT_CARD -> CreditCardIcon
    AccountType.UPI_WALLET -> WalletIcon
}

@Composable
internal fun AccountsRoute(model: AccountsViewModel, onBack: (() -> Unit)? = null) {
    val state by model.state.collectAsStateWithLifecycle()
    val editor = state.editor
    val canAdd = state.signedIn && editor == null
    FinancePage(
        title = "Accounts",
        onBack = onBack,
        trailingAction = if (state.signedIn) ({
            FinanceOverflowMenu(
                listOf(FinanceMenuAction("Refresh", enabled = !state.busy, onClick = model::refresh)),
            )
        }) else null,
        floatingAction = if (canAdd) ({ AccountAddButton(state.busy, model::openCreate) }) else null,
    ) {
        if (editor == null) {
            state.error?.let { FinanceMessage(it, error = true) }
            state.notice?.let { FinanceMessage(it) }
        }
        when {
            state.restoring -> FinanceSkeleton("Restoring session…")
            !state.signedIn -> FinanceEmptyState("Sign in required", "Sign in to view and manage your accounts.")
            else -> {
                if (state.busy && editor == null && state.accounts.isEmpty()) FinanceSkeleton("Loading accounts…")
                AccountList(state, model::openEdit)
            }
        }
    }
    if (editor != null && state.signedIn) {
        AccountForm(editor, state.busy, state.error, model::closeEditor, model::save, model::archive)
    }
}

@Composable
private fun AccountAddButton(busy: Boolean, onClick: () -> Unit) {
    ExtendedFloatingActionButton(
        onClick = { if (!busy) onClick() },
        icon = { Icon(Icons.Default.Add, null) },
        text = { Text("Add account") },
    )
}

@Composable
private fun AccountList(
    state: AccountsUiState,
    onOpen: (String) -> Unit,
) {
    if (state.accounts.isEmpty() && !state.busy && state.error == null) {
        FinanceEmptyState("No accounts yet", "Add an account to track its balance.")
    }
    state.accounts.forEach { account ->
        key(account.id) {
            FinanceCard(onClick = { onOpen(account.id) }) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FinanceGlyph {
                        Icon(
                            imageVector = accountTypeIcon(account.type),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(account.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            account.type.label + (account.suffix?.let { " · •••• $it" } ?: ""),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                }
                FinanceAmount(
                    account.balanceLabel,
                    formatCurrencyAmount(account.currency, formatMinorUnits(account.displayMinor)),
                )
                if (account.archivedAt != null) FinanceBadge("Archived")
            }
        }
    }
}

/** Option A live-card-preview sheet for creating and editing accounts. */
@Composable
private fun AccountForm(
    editor: AccountEditor,
    busy: Boolean,
    error: String?,
    onBack: () -> Unit,
    onSave: (AccountDraft) -> Unit,
    onArchive: (String) -> Unit,
) {
    val account = (editor as? AccountEditor.Edit)?.account
    val initialType = (editor as? AccountEditor.Create)?.initialType ?: AccountType.BANK
    val editable = !busy && account?.archivedAt == null
    var draft by remember(editor) {
        mutableStateOf(account?.let {
            AccountDraft(it.name, it.type, it.currency, formatMinorUnits(it.openingMinor), it.suffix.orEmpty())
        } ?: AccountDraft(type = initialType))
    }
    val archived = account?.archivedAt != null
    val isAdd = account == null

    FinanceSheet(
        title = if (isAdd) "Add account" else "Account details",
        onDismiss = onBack,
        action = null,
        busy = busy,
        error = error,
    ) {
        AccountCardPreview(account = account, draft = draft)

        if (isAdd) {
            Text(
                text = stringResource(R.string.account_type_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AccountTypeChipRow(draft.type, editable) { draft = draft.copy(type = it) }
        }

        AccountFormFields(draft = draft, isAdd = isAdd, editable = editable) { draft = it }

        AccountHelperNote(type = draft.type, isAdd = isAdd, archived = archived)

        if (account != null && !archived) {
            ArchiveButton(account.id, editable, onArchive)
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(top = 4.dp),
        )
        AccountSheetFooter(
            archived = archived,
            busy = busy,
            onCancel = onBack,
            onSubmit = { if (archived) onBack() else onSave(draft) },
        )
    }
}

@Composable
private fun AccountCardPreview(account: Account?, draft: AccountDraft) {
    val isAdd = account == null
    val placeholderName = when (draft.type) {
        AccountType.BANK -> stringResource(R.string.account_new_bank_placeholder)
        AccountType.CASH -> stringResource(R.string.account_new_cash_placeholder)
        AccountType.CREDIT_CARD -> stringResource(R.string.account_new_card_placeholder)
        AccountType.UPI_WALLET -> stringResource(R.string.account_new_wallet_placeholder)
    }
    val displayName = draft.name.trim().ifEmpty { placeholderName }
    val suffixText = draft.suffix.trim().takeIf { it.isNotEmpty() }?.let { "•••• $it" }
        ?: stringResource(R.string.account_optional_last_four)
    val amountText = if (account != null) {
        formatCurrencyAmount(account.currency, formatMinorUnits(account.displayMinor))
    } else {
        formatCurrencyAmount(draft.currency.ifBlank { "INR" }, draft.opening.ifBlank { "0.00" })
    }
    val footerRight = when {
        account?.archivedAt != null -> "Archived"
        isAdd -> stringResource(R.string.account_preview_badge)
        else -> stringResource(R.string.account_current_badge)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(accountTypeBrush(draft.type))
            .padding(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = amountText,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.Bold,
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = accountTypeIcon(draft.type),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.16f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${draft.type.label} · $suffixText",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = footerRight,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
        }
    }
}

@Composable
private fun AccountTypeChipRow(
    selectedType: AccountType,
    enabled: Boolean,
    onSelect: (AccountType) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AccountType.entries.forEach { option ->
            val isSelected = option == selectedType
            val shape = RoundedCornerShape(12.dp)
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .clip(shape)
                    .clickable(enabled = enabled, role = Role.Tab) { onSelect(option) }
                    .semantics { selected = isSelected },
                shape = shape,
                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = accountTypeIcon(option),
                        contentDescription = null,
                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = accountTypeShortLabel(option),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountFormFields(
    draft: AccountDraft,
    isAdd: Boolean,
    editable: Boolean,
    onDraftChange: (AccountDraft) -> Unit,
) {
    val fontScale = LocalDensity.current.fontScale
    val symbol = currencySymbol(draft.currency.ifBlank { "INR" })
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val sideBySide = maxWidth >= 260.dp && fontScale < 1.3f
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (sideBySide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AccountField("Account name", draft.name, editable, Modifier.weight(1f)) {
                        onDraftChange(draft.copy(name = it))
                    }
                    AccountField(stringResource(R.string.account_last_four_short), draft.suffix, editable, Modifier.width(100.dp)) {
                        onDraftChange(draft.copy(suffix = it))
                    }
                }
            } else {
                AccountField("Account name", draft.name, editable) { onDraftChange(draft.copy(name = it)) }
                AccountField("Last four digits (optional)", draft.suffix, editable) { onDraftChange(draft.copy(suffix = it)) }
            }

            if (isAdd && sideBySide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AccountField("Currency", draft.currency, editable, Modifier.width(96.dp)) {
                        onDraftChange(draft.copy(currency = it))
                    }
                    AccountField(
                        label = "Opening balance",
                        value = draft.opening,
                        enabled = editable,
                        modifier = Modifier.weight(1f),
                        prefix = symbol,
                    ) { onDraftChange(draft.copy(opening = it)) }
                }
            } else {
                if (isAdd) {
                    AccountField("Currency", draft.currency, editable) { onDraftChange(draft.copy(currency = it)) }
                }
                AccountField(
                    label = "Opening balance",
                    value = draft.opening,
                    enabled = editable,
                    prefix = symbol,
                ) { onDraftChange(draft.copy(opening = it)) }
            }
        }
    }
}

@Composable
private fun AccountHelperNote(type: AccountType, isAdd: Boolean, archived: Boolean) {
    if (archived) return
    if (isAdd && type == AccountType.CREDIT_CARD) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = financeColors.warning.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, financeColors.warning.copy(alpha = 0.3f)),
        ) {
            Text(
                text = stringResource(R.string.account_credit_card_hint),
                style = MaterialTheme.typography.bodySmall,
                color = financeColors.warning,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    } else {
        Text(
            text = stringResource(R.string.account_balance_auto_update_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AccountSheetFooter(
    archived: Boolean,
    busy: Boolean,
    onCancel: () -> Unit,
    onSubmit: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!archived) {
            OutlinedButton(
                onClick = onCancel,
                enabled = !busy,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.planning_cancel))
            }
        }
        Button(
            onClick = onSubmit,
            enabled = !busy,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.weight(if (archived) 1f else 1.5f).heightIn(min = 48.dp),
        ) {
            Text(
                when {
                    busy -> stringResource(R.string.planning_saving)
                    archived -> "Done"
                    else -> "Save account"
                },
            )
        }
    }
}

@Composable
private fun AccountField(
    label: String,
    value: String,
    enabled: Boolean,
    modifier: Modifier = Modifier.fillMaxWidth(),
    prefix: String? = null,
    update: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = update,
        modifier = modifier,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        prefix = prefix?.let { p -> { Text(p, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
        singleLine = true,
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
    )
}

@Composable
private fun ArchiveButton(id: String, enabled: Boolean, onArchive: (String) -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.Button) { confirm = true },
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.3f)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = ArchiveBoxIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = "Archive account",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Archive account?") },
            text = { Text("The balance and account history will be kept. The account will no longer be editable.") },
            confirmButton = { TextButton(onClick = { confirm = false; onArchive(id) }) { Text("Archive") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}
