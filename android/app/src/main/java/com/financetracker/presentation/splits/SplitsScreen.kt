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
import com.financetracker.domain.splits.Expense
import com.financetracker.domain.splits.Friend
import com.financetracker.domain.splits.GroupStatus
import com.financetracker.domain.splits.Share
import com.financetracker.domain.splits.SplitBill
import com.financetracker.domain.splits.SplitChange
import com.financetracker.domain.splits.SplitGroup
import com.financetracker.domain.splits.SplitStrategy
import com.financetracker.domain.splits.SplitWorkspace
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
import com.financetracker.presentation.screens.ProfileHeaderButton
import com.financetracker.presentation.screens.shouldShowTopBarProfile
import com.financetracker.presentation.theme.financeColors
import com.financetracker.R

internal sealed interface Editor {
    data class Contact(val friend: Friend? = null, val returnTo: Allocation? = null) : Editor
    data class ManageFriends(val focusFriend: Friend? = null) : Editor
    data class Group(val group: SplitGroup? = null) : Editor
    data class GroupMembers(val group: SplitGroup) : Editor
    data class GroupDetail(val group: SplitGroup) : Editor
    data class Allocation(val expense: Expense? = null, val bill: SplitBill? = null) : Editor
    data class Receive(val bill: SplitBill, val share: Share) : Editor
    data class Refund(val bill: SplitBill) : Editor
    data class Reverse(val event: CashEvent) : Editor
}

@Composable
internal fun SplitsRoute(
    model: SplitsViewModel,
    onAccounts: () -> Unit,
    transactionId: String?,
    onBack: (() -> Unit)?,
    onOpenFriend: (String) -> Unit = {},
    onOpenGroup: (String) -> Unit = {},
    onProfile: (() -> Unit)? = null,
) {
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

    val showProfile = onProfile != null && shouldShowTopBarProfile(hasBack = onBack != null)
    FinanceScreen(
        title = R.string.split_expenses,
        onBack = onBack,
        trailingAction = if (state.signedIn || showProfile) ({
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.signedIn) {
                    FinanceOverflowMenu(
                        listOf(FinanceMenuAction("Refresh", enabled = !busy, onClick = { model.refresh() })),
                    )
                }
                if (showProfile && onProfile != null) ProfileHeaderButton(onClick = onProfile)
            }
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
                SplitWorkspaceContent(
                    data = data,
                    enabled = !busy && !stale,
                    onOpenFriend = onOpenFriend,
                    onOpenGroup = onOpenGroup,
                ) {
                    model.dismissStatus()
                    editor = it
                }
            }
        }
    }
    if (data != null) editor?.let { selection ->
        EditSplitData(
            selection,
            data,
            busy,
            error,
            cancel = { if (!busy) editor = (selection as? Editor.Contact)?.returnTo },
            openEditor = { next -> model.dismissStatus(); editor = next },
            save = model::save,
            onOpenFriend = { friendId ->
                editor = null
                onOpenFriend(friendId)
            },
            addFriend = { allocation ->
                model.dismissStatus()
                editor = Editor.Contact(returnTo = allocation)
            },
        )
    }
}

@Composable
private fun SplitWorkspaceContent(
    data: SplitWorkspace,
    enabled: Boolean,
    onOpenFriend: (String) -> Unit,
    onOpenGroup: (String) -> Unit,
    edit: (Editor) -> Unit,
) {
    BalanceBentoRow(data.friends)
    FriendsRail(
        friends = data.friends,
        enabled = enabled,
        onAddFriend = { edit(Editor.Contact()) },
        onFriendClick = { friend -> onOpenFriend(friend.id) },
        onManageAll = { edit(Editor.ManageFriends()) },
    )
    val activeGroups = data.groups.filter { it.status != GroupStatus.SETTLED }
    SplitGroupsSection(
        groups = activeGroups,
        enabled = enabled,
        onNewGroup = { edit(Editor.Group()) },
        onOpenGroup = { group -> onOpenGroup(group.id) },
    )
    val ungroupedBills = data.bills.filter { it.groupId == null && !it.voided }
    if (ungroupedBills.isNotEmpty()) {
        FinanceSection("Shared bills")
        ungroupedBills.forEach { BillCard(it, data.friends, enabled, edit) }
    }
    CashHistory(data, enabled, edit)
}

@Composable
private fun BillCard(
    bill: SplitBill,
    friends: List<Friend>,
    enabled: Boolean,
    edit: (Editor) -> Unit,
) {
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
    val reversed = data.events.mapNotNull { it.reversesId }.toSet()
    val settledGroups = data.groups.filter { it.status == GroupStatus.SETTLED }
    val settledBillIds = settledGroups.flatMap { it.billIds }.toSet()
    val otherEvents = data.events.filter { it.splitId == null || it.splitId !in settledBillIds }.asReversed()
    settledGroups.forEach { group ->
        SettledGroupCard(group, data, reversed, enabled) { event -> edit(Editor.Reverse(event)) }
    }
    if (settledGroups.isEmpty() && otherEvents.isEmpty()) {
        EmptySettlementCard()
    } else if (otherEvents.isNotEmpty()) {
        FinanceCard {
            otherEvents.forEach { event ->
                CashEventRow(event, data.friends, reversed, enabled) { edit(Editor.Reverse(event)) }
            }
        }
    }
}

@Composable
internal fun EditSplitData(
    editor: Editor,
    data: SplitWorkspace,
    busy: Boolean,
    error: String?,
    cancel: () -> Unit,
    openEditor: (Editor) -> Unit,
    save: (SplitChange) -> Unit,
    onOpenFriend: (String) -> Unit = {},
    addFriend: (Editor.Allocation) -> Unit,
) {
    if (editor is Editor.Allocation) {
        AllocationDialog(editor, data.friends, data.groups, busy, error, cancel, save) { addFriend(editor) }
        return
    }
    if (editor is Editor.ManageFriends) {
        val list = if (editor.focusFriend != null) {
            listOfNotNull(data.friends.firstOrNull { it.id == editor.focusFriend.id })
        } else {
            data.friends
        }
        SplitDialog(title = "", busy = busy, failure = error, cancel = cancel, submit = null, action = null) {
            FriendManagementContent(
                friends = list,
                enabled = !busy,
                onAddFriend = { openEditor(Editor.Contact()) },
                onSelectFriend = { friend -> onOpenFriend(friend.id) },
            )
        }
        return
    }
    if (editor is Editor.Group) {
        GroupDialog(editor.group, data.friends, busy, error, cancel, save)
        return
    }
    if (editor is Editor.GroupMembers) {
        val current = data.groups.firstOrNull { it.id == editor.group.id } ?: editor.group
        GroupMembersDialog(current, data.friends, busy, error, cancel, save)
        return
    }
    if (editor is Editor.GroupDetail) {
        val current = data.groups.firstOrNull { it.id == editor.group.id } ?: editor.group
        val reversed = data.events.mapNotNull { it.reversesId }.toSet()
        SplitDialog(current.name, busy, error, cancel, submit = null, action = null) {
            GroupDetailContent(
                group = current,
                data = data,
                reversed = reversed,
                enabled = !busy,
                onMembers = { openEditor(Editor.GroupMembers(current)) },
                onEditBill = { bill -> openEditor(Editor.Allocation(bill = bill)) },
                onRefundBill = { bill -> openEditor(Editor.Refund(bill)) },
                onReceive = { bill, share -> openEditor(Editor.Receive(bill, share)) },
                onReverse = { event -> openEditor(Editor.Reverse(event)) },
            )
        }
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
        is Editor.Allocation, is Editor.ManageFriends, is Editor.Group, is Editor.GroupMembers, is Editor.GroupDetail ->
            error("Handled by dedicated form")
    }
    val change = when (editor) {
        is Editor.Contact -> SplitChange.Contact(editor.friend?.id, input.trim())
        is Editor.Receive -> selected?.let { SplitChange.Receipt(editor.bill.id, editor.share.friendId, it.id, input.trim()) }
        is Editor.Refund -> SplitChange.Refund(editor.bill.id, editor.bill.version, input.trim())
        is Editor.Reverse -> SplitChange.Reverse(editor.event.id)
        is Editor.Allocation, is Editor.ManageFriends, is Editor.Group, is Editor.GroupMembers, is Editor.GroupDetail -> null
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
private fun GroupDialog(
    group: SplitGroup?,
    friends: List<Friend>,
    busy: Boolean,
    error: String?,
    cancel: () -> Unit,
    save: (SplitChange) -> Unit,
) {
    var name by remember(group) { mutableStateOf(group?.name.orEmpty()) }
    var description by remember(group) { mutableStateOf(group?.description.orEmpty()) }
    var memberIds by remember(group) { mutableStateOf(group?.memberIds.orEmpty().toSet()) }
    val submitting: (() -> Unit)? = if (name.isBlank()) null else {
        {
            save(
                SplitChange.Group(
                    id = group?.id,
                    version = group?.version,
                    name = name.trim(),
                    description = description.trim(),
                    memberIds = if (group == null) memberIds.toList() else emptyList(),
                ),
            )
        }
    }
    SplitDialog(if (group == null) "New split group" else "Edit split group", busy, error, cancel, submitting) {
        FinanceTextField(name, { name = it }, "Group name", enabled = !busy)
        FinanceTextField(description, { description = it }, "Description (optional)", enabled = !busy)
        if (group == null) {
            val activeFriends = friends.filter { !it.archived }
            Text("Initial members", style = MaterialTheme.typography.titleMedium)
            if (activeFriends.isEmpty()) Text("No active friends yet. You can add members later.")
            activeFriends.forEach { friend ->
                val checked = friend.id in memberIds
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled = !busy, role = Role.Checkbox) { selected ->
                        memberIds = if (selected) memberIds + friend.id else memberIds - friend.id
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Checkbox(checked = checked, onCheckedChange = null, enabled = !busy)
                    Text(friend.name)
                }
            }
        }
    }
}

@Composable
private fun GroupMembersDialog(
    group: SplitGroup,
    friends: List<Friend>,
    busy: Boolean,
    error: String?,
    cancel: () -> Unit,
    save: (SplitChange) -> Unit,
) {
    SplitDialog("Members · ${group.name}", busy, error, cancel, submit = cancel, action = "Done") {
        val visible = friends.filter { !it.archived || it.id in group.memberIds }
        if (visible.isEmpty()) Text("Add friends first to manage group membership.")
        visible.forEach { friend ->
            val inGroup = friend.id in group.memberIds
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(friend.name)
                TextButton(
                    onClick = { save(SplitChange.GroupMembership(group.id, friend.id, add = !inGroup)) },
                    enabled = !busy,
                ) { Text(if (inGroup) "Remove" else "Add") }
            }
        }
    }
}

@Composable
private fun AllocationDialog(
    editor: Editor.Allocation, friends: List<Friend>, groups: List<SplitGroup>, busy: Boolean, error: String?,
    cancel: () -> Unit, save: (SplitChange) -> Unit, addFriend: () -> Unit,
) {
    var strategy by remember(editor) {
        mutableStateOf(if (editor.bill == null) SplitStrategy.EQUAL else SplitStrategy.EXACT)
    }
    var selectedGroupId by remember(editor) { mutableStateOf(editor.bill?.groupId) }
    var personal by remember(editor) { mutableStateOf(editor.bill?.personal.orEmpty()) }
    var values by remember(editor) {
        mutableStateOf(editor.bill?.shares.orEmpty().associate { it.friendId to it.amount })
    }
    val selectableGroups = groups.filter { !it.archived || it.id == editor.bill?.groupId }
    val selectedGroup = selectedGroupId?.let { gid -> groups.firstOrNull { it.id == gid } }
    val equal = strategy == SplitStrategy.EQUAL
    val unit = if (strategy == SplitStrategy.PERCENTAGE) "%" else currencySymbol(editor.bill?.currency ?: editor.expense?.currency.orEmpty())
    val submitting: (() -> Unit)? = if (values.isEmpty()) null else {
        {
            save(
                SplitChange.Allocation(
                    expense = editor.expense,
                    bill = editor.bill,
                    strategy = strategy,
                    personal = personal.trim().takeUnless { equal },
                    members = values.mapValues { (_, value) -> value.trim().takeUnless { equal } },
                    groupId = selectedGroupId,
                    updateGroup = editor.bill != null && selectedGroupId != editor.bill.groupId,
                ),
            )
        }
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
        if (selectableGroups.isNotEmpty()) {
            Text("Group (optional)", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = selectedGroupId == null,
                    enabled = !busy,
                    onClick = { selectedGroupId = null },
                    label = { Text("No group") },
                )
                selectableGroups.forEach { group ->
                    FilterChip(
                        selected = selectedGroupId == group.id,
                        enabled = !busy,
                        onClick = {
                            selectedGroupId = group.id
                            values = values.filterKeys { it in group.memberIds }
                        },
                        label = { Text(group.name) },
                    )
                }
            }
        }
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
        val available = friends.filter { friend ->
            val allowedByArchive = !friend.archived || bill?.shares?.any { it.friendId == friend.id } == true
            val allowedByGroup = selectedGroup == null || friend.id in selectedGroup.memberIds
            allowedByArchive && allowedByGroup
        }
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
    action: String? = "Save", content: @Composable () -> Unit,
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
