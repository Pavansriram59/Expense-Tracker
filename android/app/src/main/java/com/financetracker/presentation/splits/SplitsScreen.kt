package com.financetracker.presentation.splits

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.domain.splits.CashEvent
import com.financetracker.domain.splits.CashKind
import com.financetracker.domain.splits.Expense
import com.financetracker.domain.splits.Friend
import com.financetracker.domain.splits.Share
import com.financetracker.domain.splits.SplitBill
import com.financetracker.domain.splits.SplitChange
import com.financetracker.domain.splits.SplitStrategy
import com.financetracker.domain.splits.SplitWorkspace
import com.financetracker.domain.transactions.formatTransactionDate
import com.financetracker.presentation.components.FinanceAmount
import com.financetracker.presentation.components.FinanceBadge
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceMenuAction
import com.financetracker.presentation.components.FinanceMessage
import com.financetracker.presentation.components.FinanceOverflowMenu
import com.financetracker.presentation.components.FinanceSection
import com.financetracker.presentation.components.FinanceSheet
import com.financetracker.presentation.components.FinanceSkeleton
import com.financetracker.presentation.components.FinanceTextField
import com.financetracker.presentation.components.currencySymbol
import com.financetracker.presentation.components.formatCurrencyAmount
import com.financetracker.presentation.screens.FinanceScreen
import com.financetracker.presentation.theme.financeColors
import com.financetracker.R

private sealed interface Editor {
    data class Contact(val friend: Friend? = null, val returnTo: Allocation? = null) : Editor
    data class Allocation(val expense: Expense? = null, val bill: SplitBill? = null) : Editor
    data class Receive(val bill: SplitBill, val share: Share) : Editor
    data class Refund(val bill: SplitBill) : Editor
    data class Reverse(val event: CashEvent) : Editor
}

@Composable
internal fun SplitsRoute(model: SplitsViewModel, onAccounts: () -> Unit, transactionId: String?, onBack: (() -> Unit)?) {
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
    LaunchedEffect(state.status) {
        val saved = state.status as? SplitStatus.Saved ?: return@LaunchedEffect
        editor = if (saved.refreshFailed) null else (editor as? Editor.Contact)?.returnTo
    }

    FinanceScreen(
        title = R.string.split_expenses,
        onBack = onBack,
        trailingAction = if (state.signedIn) ({
            FinanceOverflowMenu(
                listOf(FinanceMenuAction("Refresh", enabled = !busy, onClick = { model.refresh() })),
            )
        }) else null,
    ) {
        if (!state.signedIn) {
            Text("Sign in to view your split expenses.")
            TextButton(onClick = onAccounts) { Text("Open accounts") }
        } else {
            state.requestError?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { model.prepareExpense(transactionId) }) { Text("Retry payment lookup") }
            }
            if (busy && data == null) FinanceSkeleton("Loading split expenses…")
            (state.status as? SplitStatus.Saved)?.let {
                Text(if (it.refreshFailed) "Saved, but refresh failed. Refresh before making another change." else "Saved.")
            }
            if (editor == null && error != null) FinanceMessage(error, error = true)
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
        EditSplitData(selection, data, busy, error, cancel = {
            if (!busy) editor = (selection as? Editor.Contact)?.returnTo
        }, save = model::save, addFriend = { allocation ->
            model.dismissStatus()
            editor = Editor.Contact(returnTo = allocation)
        })
    }
}

@Composable
private fun SplitWorkspaceContent(
    data: SplitWorkspace, enabled: Boolean, page: (Int) -> Unit,
    save: (SplitChange) -> Unit, edit: (Editor) -> Unit,
) {
    FinanceSection("Friends and balances")
    FinanceCard {
        TextButton(onClick = { edit(Editor.Contact()) }, enabled = enabled) { Text("Add friend") }
        data.friends.forEach { friend ->
            Text(friend.name + if (friend.archived) " (archived)" else "")
            friend.balances.forEach { (currency, amount) ->
                Text("${formatCurrencyAmount(currency, amount)} owed to you", color = financeColors.settlement)
            }
            FlowRow {
                TextButton(onClick = { edit(Editor.Contact(friend)) }, enabled = enabled) { Text("Edit") }
                TextButton(onClick = { save(SplitChange.Contact(friend.id, archived = !friend.archived)) },
                    enabled = enabled) { Text(if (friend.archived) "Restore" else "Archive") }
            }
        }
    }
    FinanceSection("Split a posted expense")
    FinanceCard {
        if (data.expenses.isEmpty()) Text("No unsplit expenses on this page.")
        data.expenses.forEach { expense ->
            TextButton(onClick = { edit(Editor.Allocation(expense = expense)) }, enabled = enabled) {
                Text("${expense.name} · ${formatCurrencyAmount(expense.currency, expense.amount)}")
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
        FinanceAmount("Original payment", formatCurrencyAmount(bill.currency, bill.gross))
        if (bill.voided) Text("Voided")
        else {
            FinanceAmount("Your share · counts as spending", formatCurrencyAmount(bill.currency, bill.personal), financeColors.expense)
            if (bill.refunded != "0.00") Text("Refunded: ${formatCurrencyAmount(bill.currency, bill.refunded)}")
            if (bill.gross != bill.refunded) FlowRow {
                TextButton(onClick = { edit(Editor.Allocation(bill = bill)) }, enabled = enabled) { Text("Edit allocation") }
                TextButton(onClick = { edit(Editor.Refund(bill)) }, enabled = enabled) { Text("Record refund") }
            }
        }
        if (bill.shares.isNotEmpty()) {
            HorizontalDivider()
            Text("Friends’ shares", style = MaterialTheme.typography.titleMedium)
        }
        bill.shares.forEach { share ->
            val name = friends.firstOrNull { it.id == share.friendId }?.name ?: "Friend"
            Text(name, style = MaterialTheme.typography.labelLarge)
            Text("${formatCurrencyAmount(bill.currency, share.amount)} allocated", style = MaterialTheme.typography.bodyMedium)
            if (!bill.voided) {
                if (share.outstanding == "0.00") FinanceBadge("Settled", financeColors.settlement)
                else FinanceAmount("Still owed to you", formatCurrencyAmount(bill.currency, share.outstanding), financeColors.settlement)
            }
            if (!bill.voided && share.outstanding != "0.00") {
                TextButton(onClick = { edit(Editor.Receive(bill, share)) }, enabled = enabled) { Text("Record settlement") }
            }
        }
    }
}

@Composable
private fun CashHistory(data: SplitWorkspace, enabled: Boolean, edit: (Editor) -> Unit) {
    FinanceSection("Settlement history")
    FinanceCard {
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
            Text("$name · ${formatCurrencyAmount(event.currency, event.amount)} · ${formatTransactionDate(event.date)}")
            if (event.kind == CashKind.RECEIPT && event.id !in reversed) {
                TextButton(onClick = { edit(Editor.Reverse(event)) }, enabled = enabled) { Text("Reverse receipt") }
            }
        }
    }
}

@Composable
private fun EditSplitData(
    editor: Editor, data: SplitWorkspace, busy: Boolean, error: String?,
    cancel: () -> Unit, save: (SplitChange) -> Unit, addFriend: (Editor.Allocation) -> Unit,
) {
    if (editor is Editor.Allocation) {
        AllocationDialog(editor, data.friends, busy, error, cancel, save) { addFriend(editor) }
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
    cancel: () -> Unit, save: (SplitChange) -> Unit, addFriend: () -> Unit,
) {
    var strategy by remember(editor) {
        mutableStateOf(if (editor.bill == null) SplitStrategy.EQUAL else SplitStrategy.EXACT)
    }
    var personal by remember(editor) { mutableStateOf(editor.bill?.personal.orEmpty()) }
    var values by remember(editor) {
        mutableStateOf(editor.bill?.shares.orEmpty().associate { it.friendId to it.amount })
    }
    val equal = strategy == SplitStrategy.EQUAL
    val unit = if (strategy == SplitStrategy.PERCENTAGE) "%" else currencySymbol(editor.bill?.currency ?: editor.expense?.currency.orEmpty())
    val submitting: (() -> Unit)? = if (values.isEmpty()) null else {
        { save(SplitChange.Allocation(editor.expense, editor.bill, strategy, personal.trim().takeUnless { equal },
            values.mapValues { (_, value) -> value.trim().takeUnless { equal } })) }
    }
    SplitDialog(if (editor.bill == null) "Set up split" else "Edit allocation", busy, error, cancel, submitting,
        action = "Save split") {
        val bill = editor.bill
        val expense = editor.expense
        val currency = bill?.currency ?: expense?.currency.orEmpty()
        val amount = bill?.gross ?: expense?.amount.orEmpty()
        FinanceAmount("Original payment", formatCurrencyAmount(currency, amount))
        Text("Your share counts as spending. Friends’ allocations are money owed to you.",
            style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SplitStrategy.entries.forEach { option ->
                FilterChip(selected = strategy == option, enabled = !busy, onClick = { strategy = option },
                    label = { Text(option.label) })
            }
        }
        Text(when (strategy) {
            SplitStrategy.EQUAL -> "Split evenly between you and the friends you select."
            SplitStrategy.EXACT -> "Enter each person’s amount, including yours."
            SplitStrategy.PERCENTAGE -> "Enter each person’s percentage. Together they must total 100%."
        }, style = MaterialTheme.typography.bodyMedium)
        if (!equal) FinanceTextField(personal, { personal = it }, "Your share ($unit)",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), enabled = !busy)
        val available = friends.filter { friend -> !friend.archived || bill?.shares?.any { it.friendId == friend.id } == true }
        Text("Friends sharing this expense", style = MaterialTheme.typography.titleMedium)
        if (available.isEmpty()) TextButton(onClick = addFriend, enabled = !busy) { Text("Add a friend") }
        available.forEach { friend ->
            val selected = friend.id in values
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(selected, enabled = !busy, role = Role.Checkbox) { checked ->
                    values = if (checked) values + (friend.id to "") else values - friend.id
                },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Checkbox(checked = selected, onCheckedChange = null, enabled = !busy)
                Text(friend.name)
            }
            if (!equal && selected) {
                FinanceTextField(values[friend.id].orEmpty(), { values = values + (friend.id to it) },
                    "${friend.name} owes ($unit)", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    enabled = !busy)
            }
        }
    }
}

@Composable
private fun SplitDialog(
    title: String, busy: Boolean, failure: String?, cancel: () -> Unit, submit: (() -> Unit)?,
    action: String = "Save", content: @Composable () -> Unit,
) {
    FinanceSheet(title, cancel, action, { submit?.invoke() }, enabled = submit != null, busy = busy, error = failure) {
        content()
    }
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
