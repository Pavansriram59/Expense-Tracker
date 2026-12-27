package com.financetracker.presentation.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
import com.financetracker.presentation.components.FinanceLoadingState
import com.financetracker.presentation.components.FinanceMessage
import com.financetracker.presentation.components.FinancePage
import com.financetracker.presentation.components.FinanceSheet
import com.financetracker.presentation.components.FinanceSkeleton
import com.financetracker.presentation.components.FinanceTextField

@Composable
internal fun AccountsRoute(model: AccountsViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val editor = state.editor
    val canAdd = state.signedIn && editor == null
    FinancePage(
        title = "Accounts",
        floatingAction = if (canAdd) ({ AccountAddButton(state.busy, model::openCreate) }) else null,
    ) {
        if (editor == null) {
            state.error?.let { FinanceMessage(it, error = true) }
            state.notice?.let { FinanceMessage(it) }
        }
        when {
            state.restoring -> FinanceSkeleton("Restoring session…")
            !state.signedIn -> AccountSignIn(state, model::clearAuthFeedback, model::signIn, model::register)
            else -> {
                if (state.busy && editor == null && state.accounts.isEmpty()) FinanceSkeleton("Loading accounts…")
                AccountList(state, model::refresh, model::signOut, model::openEdit)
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
private fun AccountSignIn(
    state: AccountsUiState,
    onModeChange: () -> Unit,
    onSignIn: (String, String) -> Unit,
    onRegister: (String, String, String) -> Unit,
) {
    var create by rememberSaveable { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    // Never persist passwords to saved instance state.
    var password by remember { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }
    LaunchedEffect(state.registered) { if (state.registered) create = false }
    val registering = create && !state.registered
    val valid = email.isNotBlank() && password.isNotEmpty() &&
        (!registering || (name.trim().length in 1..150 && password.codePointCount(0, password.length) in 8..128))
    val submit = {
        if (!state.busy && valid) {
            if (registering) onRegister(name, email, password) else onSignIn(email, password)
            password = ""
            reveal = false
        }
    }
    FinanceCard {
        Text(if (registering) "Create your TrueSpend profile" else "Sign in to TrueSpend",
            style = MaterialTheme.typography.titleLarge)
        if (registering) FinanceTextField(name, { name = it }, "Full name", enabled = !state.busy)
        FinanceTextField(email, { email = it }, "Email",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            enabled = !state.busy)
        OutlinedTextField(
            password, { password = it }, modifier = Modifier.fillMaxWidth(),
            label = { Text("Password") }, singleLine = true,
            supportingText = if (registering) ({ Text("8–128 characters") }) else null,
            visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            trailingIcon = { TextButton(onClick = { reveal = !reveal }) { Text(if (reveal) "Hide" else "Show") } },
            enabled = !state.busy, shape = MaterialTheme.shapes.small,
        )
        Button(onClick = submit, enabled = !state.busy && valid, modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small) {
            Text(if (registering) "Create profile" else "Sign in")
        }
        if (state.busy) FinanceLoadingState(if (registering) "Creating profile…" else "Signing in…")
        TextButton(onClick = {
            create = !registering
            password = ""
            reveal = false
            onModeChange()
        }, enabled = !state.busy) {
            Text(if (registering) "Already have a profile? Sign in" else "New to TrueSpend? Create a profile")
        }
    }
}

@Composable
private fun AccountList(
    state: AccountsUiState,
    onRefresh: () -> Unit,
    onSignOut: () -> Unit,
    onOpen: (String) -> Unit,
) {
    FlowRow {
        TextButton(onClick = onRefresh, enabled = !state.busy) { Text("Refresh") }
        TextButton(onClick = onSignOut, enabled = !state.busy) { Text("Sign out") }
    }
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
            FinanceAmount(account.balanceLabel, "${account.currency} ${formatMinorUnits(account.displayMinor)}")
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
        if (account != null) AccountFacts(account)
        AccountField("Account name", draft.name, editable) { draft = draft.copy(name = it) }
        AccountField("Last four digits (optional)", draft.suffix, editable) { draft = draft.copy(suffix = it) }
        if (account == null) {
            AccountTypeMenu(draft.type, editable) { draft = draft.copy(type = it) }
            AccountField("Currency", draft.currency, editable) { draft = draft.copy(currency = it) }
            AccountField("Opening balance", draft.opening, editable) { draft = draft.copy(opening = it) }
            if (draft.type == AccountType.CREDIT_CARD) Text("Enter the amount owed as a negative opening balance.")
        } else if (!archived) ArchiveButton(account.id, editable, onArchive)
    }
}

@Composable
private fun AccountFacts(account: Account) {
    Text(account.type.label + if (account.archivedAt != null) " · Archived" else "")
    Text("Opening balance: ${account.currency} ${formatMinorUnits(account.openingMinor)}")
    Text("${account.balanceLabel}: ${account.currency} ${formatMinorUnits(account.displayMinor)}")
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
