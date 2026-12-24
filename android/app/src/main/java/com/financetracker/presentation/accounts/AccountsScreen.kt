package com.financetracker.presentation.accounts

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.R
import com.financetracker.domain.accounts.Account
import com.financetracker.domain.accounts.AccountDraft
import com.financetracker.domain.accounts.AccountType
import com.financetracker.domain.accounts.formatMinorUnits
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceEmptyState
import com.financetracker.presentation.components.FinanceLoadingState
import com.financetracker.presentation.theme.FinanceSpacing

@Composable
internal fun AccountsRoute(model: AccountsViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val editor = state.editor
    BackHandler(enabled = editor != null, onBack = model::closeEditor)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(FinanceSpacing.large),
            verticalArrangement = Arrangement.spacedBy(FinanceSpacing.medium),
        ) {
            val title = when (editor) {
                AccountEditor.Create -> "Create account"
                is AccountEditor.Edit -> "Account details"
                null -> "Accounts"
            }
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            state.notice?.let { Text(it) }
            if (state.busy) FinanceLoadingState("Working…")
            when {
                !state.signedIn -> AccountSignIn(state.busy, model::signIn)
                editor != null -> AccountForm(editor, state.busy, model::closeEditor, model::save, model::archive)
                else -> AccountList(state, model::openCreate, model::refresh, model::signOut, model::openEdit)
            }
        }
    }
}

@Composable
private fun AccountSignIn(busy: Boolean, onSignIn: (String, String) -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Text(stringResource(R.string.account_sign_in_hint, stringResource(R.string.app_name)))
    OutlinedTextField(
        email, { email = it }, label = { Text("Email") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), enabled = !busy,
    )
    OutlinedTextField(
        password, { password = it }, label = { Text("Password") }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), enabled = !busy,
    )
    Button(
        enabled = !busy && email.isNotBlank() && password.isNotEmpty(),
        onClick = { onSignIn(email, password); password = "" },
    ) { Text("Sign in") }
}

@Composable
private fun AccountList(
    state: AccountsUiState,
    onCreate: () -> Unit,
    onRefresh: () -> Unit,
    onSignOut: () -> Unit,
    onOpen: (String) -> Unit,
) {
    Button(onClick = onCreate, enabled = !state.busy) { Text("Add account") }
    Row {
        TextButton(onClick = onRefresh, enabled = !state.busy) { Text("Refresh") }
        TextButton(onClick = onSignOut, enabled = !state.busy) { Text("Sign out") }
    }
    if (state.accounts.isEmpty() && !state.busy && state.error == null) {
        FinanceEmptyState("No accounts yet", "Add an account to track its balance.")
    }
    state.accounts.forEach { account ->
        FinanceCard {
            Text(account.name, style = MaterialTheme.typography.titleMedium)
            Text(account.type.label + if (account.archivedAt != null) " · Archived" else "")
            Text("${account.balanceLabel}: ${account.currency} ${formatMinorUnits(account.displayMinor)}")
            TextButton(onClick = { onOpen(account.id) }, enabled = !state.busy) { Text("View account") }
        }
    }
}

@Composable
private fun AccountForm(
    editor: AccountEditor,
    busy: Boolean,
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
    TextButton(onClick = onBack, enabled = !busy) { Text("Back to accounts") }
    AccountField("Account name", draft.name, editable) { draft = draft.copy(name = it) }
    AccountField("Last four digits (optional)", draft.suffix, editable) { draft = draft.copy(suffix = it) }
    if (account == null) {
        AccountTypeMenu(draft.type, editable) { draft = draft.copy(type = it) }
        AccountField("Currency", draft.currency, editable) { draft = draft.copy(currency = it) }
        AccountField("Opening balance", draft.opening, editable) { draft = draft.copy(opening = it) }
        if (draft.type == AccountType.CREDIT_CARD) Text("Enter the amount owed as a negative opening balance.")
    } else {
        AccountFacts(account)
    }
    if (account?.archivedAt == null) {
        Button(onClick = { onSave(draft) }, enabled = editable) { Text("Save account") }
        if (account != null) ArchiveButton(account.id, editable, onArchive)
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
