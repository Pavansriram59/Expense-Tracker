package com.financetracker.presentation.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.domain.accounts.Account
import com.financetracker.domain.accounts.AccountDraft
import com.financetracker.domain.accounts.AccountType
import com.financetracker.domain.accounts.formatMinorUnits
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
import com.financetracker.presentation.components.formatCurrencyAmount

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
        FinanceCard(onClick = { onOpen(account.id) }, enabled = !state.busy) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                FinanceGlyph { Icon(Icons.Default.AccountBox, null) }
                Column(Modifier.weight(1f)) {
                    Text(account.name, style = MaterialTheme.typography.titleMedium)
                    Text(account.type.label + (account.suffix?.let { " · •••• $it" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
            }
            FinanceAmount(account.balanceLabel, formatCurrencyAmount(account.currency, formatMinorUnits(account.displayMinor)))
            if (account.archivedAt != null) FinanceBadge("Archived")
        }
    }
}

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
    val editable = !busy && account?.archivedAt == null
    var draft by remember(editor) {
        mutableStateOf(account?.let {
            AccountDraft(it.name, it.type, it.currency, formatMinorUnits(it.openingMinor), it.suffix.orEmpty())
        } ?: AccountDraft())
    }
    val archived = account?.archivedAt != null
    FinanceSheet(
        title = if (account == null) "Add account" else "Account details",
        onDismiss = onBack, action = if (archived) "Done" else "Save account", busy = busy,
        onSubmit = { if (archived) onBack() else onSave(draft) }, error = error,
    ) {
        if (account != null) AccountFacts(account, showOpening = archived)
        AccountField("Account name", draft.name, editable) { draft = draft.copy(name = it) }
        AccountField("Last four digits (optional)", draft.suffix, editable) { draft = draft.copy(suffix = it) }
        if (account == null) {
            AccountTypeMenu(draft.type, editable) { draft = draft.copy(type = it) }
            AccountField("Currency", draft.currency, editable) { draft = draft.copy(currency = it) }
        }
        if (!archived) {
            AccountField("Opening balance", draft.opening, editable) { draft = draft.copy(opening = it) }
            if (draft.type == AccountType.CREDIT_CARD) {
                Text("Enter the amount owed as a negative opening balance.")
            } else if (account != null) {
                Text(
                    "Current balance updates automatically from confirmed transactions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (account != null && !archived) ArchiveButton(account.id, editable, onArchive)
    }
}

@Composable
private fun AccountFacts(account: Account, showOpening: Boolean) {
    Text(account.type.label + if (account.archivedAt != null) " · Archived" else "")
    if (showOpening) Text("Opening balance: ${formatCurrencyAmount(account.currency, formatMinorUnits(account.openingMinor))}")
    Text("${account.balanceLabel}: ${formatCurrencyAmount(account.currency, formatMinorUnits(account.displayMinor))}")
}

@Composable
private fun AccountField(label: String, value: String, enabled: Boolean, update: (String) -> Unit) {
    OutlinedTextField(
        value, update, modifier = Modifier.fillMaxWidth(), label = { Text(label) },
        singleLine = true, enabled = enabled,
    )
}

@Composable
private fun AccountTypeMenu(type: AccountType, enabled: Boolean, onSelect: (AccountType) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }, enabled = enabled) { Text("Account type: ${type.label}") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            AccountType.entries.forEach { option ->
                DropdownMenuItem(text = { Text(option.label) }, onClick = { onSelect(option); expanded = false })
            }
        }
    }
}

@Composable
private fun ArchiveButton(id: String, enabled: Boolean, onArchive: (String) -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    TextButton(onClick = { confirm = true }, enabled = enabled) { Text("Archive account") }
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
