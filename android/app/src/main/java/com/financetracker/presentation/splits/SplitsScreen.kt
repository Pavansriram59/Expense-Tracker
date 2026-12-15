package com.financetracker.presentation.splits

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.R
import com.financetracker.domain.splits.CashEvent
import com.financetracker.domain.splits.CashKind
import com.financetracker.domain.splits.Expense
import com.financetracker.domain.splits.Friend
import com.financetracker.domain.splits.Share
import com.financetracker.domain.splits.SplitBill
import com.financetracker.domain.splits.SplitChange
import com.financetracker.domain.splits.SplitStrategy
import com.financetracker.domain.splits.SplitWorkspace
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceTextField
import com.financetracker.presentation.screens.FinanceScreen
import com.financetracker.presentation.theme.FinanceSpacing

private sealed interface Editor {
    data class Contact(val friend: Friend? = null) : Editor
    data class Allocation(val expense: Expense? = null, val bill: SplitBill? = null) : Editor
    data class Receive(val bill: SplitBill, val share: Share) : Editor
    data class Refund(val bill: SplitBill) : Editor
    data class Reverse(val event: CashEvent) : Editor
}

@Composable
internal fun SplitsRoute(model: SplitsViewModel, onAccounts: () -> Unit, transactionId: String?, onBack: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    var editor by remember(state.signedIn) { mutableStateOf<Editor?>(null) }
    val busy = state.status == SplitStatus.Working
    val error = (state.status as? SplitStatus.Failed)?.message
    val data = state.data
    var handoffHandled by remember(transactionId, state.signedIn) { mutableStateOf(false) }
    LaunchedEffect(Unit) { model.refresh() }
    LaunchedEffect(transactionId, state.signedIn) { model.prepareExpense(transactionId) }
    LaunchedEffect(data, state.requestedExpense) {
        val expense = state.requestedExpense
        if (!handoffHandled && data != null && expense?.id == transactionId && expense != null) {
            val existing = data.bills.firstOrNull { it.transactionId == expense.id }
            editor = if (existing == null) Editor.Allocation(expense = expense) else Editor.Allocation(bill = existing)
            handoffHandled = true
        }
    }
    LaunchedEffect(state.status) { if (state.status is SplitStatus.Saved) editor = null }

    FinanceScreen(R.string.split_expenses, onBack) {
        if (!state.signedIn) {
            Text("Sign in to view your split expenses.")
            TextButton(onClick = onAccounts) { Text("Open accounts") }
        } else {
            TextButton(onClick = { model.refresh() }, enabled = !busy) { Text("Refresh") }
            state.requestError?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { model.prepareExpense(transactionId) }) { Text("Retry payment lookup") }
            }
            if (busy) Text("Updating…")
            (state.status as? SplitStatus.Saved)?.let {
                Text(if (it.refreshFailed) "Saved, but refresh failed. Refresh before making another change." else "Saved.")
            }
            if (editor == null && error != null) Text(error, color = MaterialTheme.colorScheme.error)
            if (data != null) {
                val stale = (state.status as? SplitStatus.Saved)?.refreshFailed == true
                SplitWorkspaceContent(data, !busy && !stale, { model.refresh(it) }, model::save) {
                    model.dismissStatus()
                    editor = it
                }
            }
        }
    }
    if (data != null) editor?.let { selection ->
        EditSplitData(selection, data, busy, error, { if (!busy) editor = null }, model::save)
    }
}

@Composable
private fun SplitWorkspaceContent(
    data: SplitWorkspace, enabled: Boolean, page: (Int) -> Unit,
    save: (SplitChange) -> Unit, edit: (Editor) -> Unit,
) {
    FinanceCard {
        Text("Friends and balances", style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = { edit(Editor.Contact()) }, enabled = enabled) { Text("Add friend") }
        data.friends.forEach { friend ->
            Text(friend.name + if (friend.archived) " (archived)" else "")
            friend.balances.forEach { (currency, amount) -> Text("$currency $amount due") }
            Row {
                TextButton(onClick = { edit(Editor.Contact(friend)) }, enabled = enabled) { Text("Edit") }
                TextButton(onClick = { save(SplitChange.Contact(friend.id, archived = !friend.archived)) },
                    enabled = enabled) { Text(if (friend.archived) "Restore" else "Archive") }
            }
        }
    }
    FinanceCard {
        Text("Split a posted expense", style = MaterialTheme.typography.titleMedium)
        if (data.expenses.isEmpty()) Text("No unsplit expenses on this page.")
        data.expenses.forEach { expense ->
            TextButton(onClick = { edit(Editor.Allocation(expense = expense)) }, enabled = enabled) {
                Text("${expense.name} · ${expense.currency} ${expense.amount}")
            }
        }
        Row {
            TextButton(onClick = { page(data.page - 1) }, enabled = enabled && data.page > 1) { Text("Previous") }
            TextButton(onClick = { page(data.page + 1) }, enabled = enabled && data.more) { Text("Next") }
        }
    }
    data.bills.forEach { BillCard(it, data.friends, enabled, edit) }
    CashHistory(data, enabled, edit)
}

@Composable
private fun BillCard(bill: SplitBill, friends: List<Friend>, enabled: Boolean, edit: (Editor) -> Unit) {
    FinanceCard {
        Text(bill.name, style = MaterialTheme.typography.titleMedium)
        Text("Original payment: ${bill.currency} ${bill.gross}")
        if (bill.voided) Text("Voided")
        else {
            Text("Personal share: ${bill.currency} ${bill.personal}")
            if (bill.refunded != "0.00") Text("Refunded: ${bill.currency} ${bill.refunded}")
            if (bill.gross != bill.refunded) Row {
                TextButton(onClick = { edit(Editor.Allocation(bill = bill)) }, enabled = enabled) { Text("Edit allocation") }
                TextButton(onClick = { edit(Editor.Refund(bill)) }, enabled = enabled) { Text("Record refund") }
            }
        }
        bill.shares.forEach { share ->
            val name = friends.firstOrNull { it.id == share.friendId }?.name ?: "Friend"
            Text("$name · ${bill.currency} ${share.outstanding} due")
            if (!bill.voided && share.outstanding != "0.00") {
                TextButton(onClick = { edit(Editor.Receive(bill, share)) }, enabled = enabled) { Text("Record settlement") }
            }
        }
    }
}

@Composable
private fun CashHistory(data: SplitWorkspace, enabled: Boolean, edit: (Editor) -> Unit) {
    FinanceCard {
        Text("Settlement history", style = MaterialTheme.typography.titleMedium)
        if (data.events.isEmpty()) Text("No settlements recorded.")
        val reversed = data.events.mapNotNull { it.reversesId }.toSet()
        data.events.asReversed().forEach { event ->
            val label = when (event.kind) {
                CashKind.RECEIPT -> if (event.id in reversed) "Reversed receipt" else "Receipt"
                CashKind.REVERSAL -> "Receipt reversal"
                CashKind.REFUND -> "Merchant refund"
            }
            val friend = data.friends.firstOrNull { it.id == event.friendId }?.name
            val name = if (friend == null) label else "$friend · $label"
            Text("$name · ${event.currency} ${event.amount} · ${event.date.take(10)}")
            if (event.kind == CashKind.RECEIPT && event.id !in reversed) {
                TextButton(onClick = { edit(Editor.Reverse(event)) }, enabled = enabled) { Text("Reverse receipt") }
            }
        }
    }
}

@Composable
private fun EditSplitData(
    editor: Editor, data: SplitWorkspace, busy: Boolean, error: String?,
    cancel: () -> Unit, save: (SplitChange) -> Unit,
) {
    if (editor is Editor.Allocation) {
        AllocationDialog(editor, data.friends, busy, error, cancel, save)
        return
    }
    val accounts = if (editor is Editor.Receive) data.accounts.filter { it.currency == editor.bill.currency } else emptyList()
    var selected by remember(editor) { mutableStateOf(accounts.firstOrNull()) }
    var input by remember(editor) {
        mutableStateOf(when (editor) {
            is Editor.Contact -> editor.friend?.name.orEmpty()
            is Editor.Receive -> editor.share.outstanding
            else -> ""
        })
    }
    val title = when (editor) {
        is Editor.Contact -> if (editor.friend == null) "Add friend" else "Edit friend"
        is Editor.Receive -> "Record settlement"
        is Editor.Refund -> "Record merchant refund"
        is Editor.Reverse -> "Reverse receipt?"
        is Editor.Allocation -> error("Allocation has a dedicated form")
    }
    val change = when (editor) {
        is Editor.Contact -> SplitChange.Contact(editor.friend?.id, input.trim())
        is Editor.Receive -> selected?.let { SplitChange.Receipt(editor.bill.id, editor.share.friendId, it.id, input.trim()) }
        is Editor.Refund -> SplitChange.Refund(editor.bill.id, editor.bill.version, input.trim())
        is Editor.Reverse -> SplitChange.Reverse(editor.event.id)
        is Editor.Allocation -> null
    }
    SplitDialog(title, busy, error, cancel, change?.let { { save(it) } }) {
        when (editor) {
            is Editor.Reverse -> Text("This compensates the payment and reopens the debt.")
            is Editor.Contact -> FinanceTextField(input, { input = it }, "Name", enabled = !busy)
            is Editor.Receive -> {
                Choice(selected?.name ?: "No active same-currency account", accounts, { it.name }, { selected = it }, !busy)
                FinanceTextField(input, { input = it }, "Amount (full or partial)", enabled = !busy)
            }
            else -> FinanceTextField(input, { input = it }, "Refund amount", enabled = !busy)
        }
    }
}

@Composable
private fun AllocationDialog(
    editor: Editor.Allocation, friends: List<Friend>, busy: Boolean, error: String?,
    cancel: () -> Unit, save: (SplitChange) -> Unit,
) {
    var strategy by remember(editor) {
        mutableStateOf(if (editor.bill == null) SplitStrategy.EQUAL else SplitStrategy.EXACT)
    }
    var personal by remember(editor) { mutableStateOf(editor.bill?.personal.orEmpty()) }
    var values by remember(editor) {
        mutableStateOf(editor.bill?.shares.orEmpty().associate { it.friendId to it.amount })
    }
    val equal = strategy == SplitStrategy.EQUAL
    val unit = if (strategy == SplitStrategy.PERCENTAGE) "%" else editor.bill?.currency ?: editor.expense?.currency
    val submitting: (() -> Unit)? = if (values.isEmpty()) null else {
        { save(SplitChange.Allocation(editor.expense, editor.bill, strategy, personal.trim().takeUnless { equal },
            values.mapValues { (_, value) -> value.trim().takeUnless { equal } })) }
    }
    SplitDialog(if (editor.bill == null) "Allocate a payment" else "Edit allocation", busy, error, cancel, submitting) {
        Choice(strategy.label, SplitStrategy.entries, { it.label }, { strategy = it }, !busy)
        if (!equal) FinanceTextField(personal, { personal = it }, "Your share ($unit)", enabled = !busy)
        val available = friends.filter { friend -> !friend.archived || editor.bill?.shares?.any { it.friendId == friend.id } == true }
        if (available.isEmpty()) Text("Add a friend first.")
        available.forEach { friend ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = friend.id in values, onCheckedChange = { checked ->
                    values = if (checked) values + (friend.id to "") else values - friend.id
                }, enabled = !busy)
                Text(friend.name)
            }
            if (!equal && friend.id in values) {
                FinanceTextField(values[friend.id].orEmpty(), { values = values + (friend.id to it) },
                    "${friend.name} ($unit)", enabled = !busy)
            }
        }
    }
}

@Composable
private fun SplitDialog(
    title: String, busy: Boolean, failure: String?, cancel: () -> Unit, submit: (() -> Unit)?,
    content: @Composable () -> Unit,
) {
    AlertDialog(onDismissRequest = cancel, title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(FinanceSpacing.small)) {
                content()
                if (failure != null) Text(failure, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = { submit?.invoke() }, enabled = !busy && submit != null) { Text("Save") } },
        dismissButton = { TextButton(onClick = cancel, enabled = !busy) { Text("Cancel") } },
    )
}

@Composable
private fun <T> Choice(current: String, options: List<T>, label: (T) -> String, select: (T) -> Unit, enabled: Boolean) {
    var open by remember { mutableStateOf(false) }
    Column {
        TextButton(onClick = { open = true }, enabled = enabled && options.isNotEmpty()) { Text(current) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(label(option)) }, onClick = { select(option); open = false })
            }
        }
    }
}
