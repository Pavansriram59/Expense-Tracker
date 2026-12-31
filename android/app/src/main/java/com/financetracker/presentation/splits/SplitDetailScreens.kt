package com.financetracker.presentation.splits

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.domain.splits.CashEvent
import com.financetracker.domain.splits.CashKind
import com.financetracker.domain.splits.Friend
import com.financetracker.domain.splits.GroupStatus
import com.financetracker.domain.splits.SplitBill
import com.financetracker.domain.splits.SplitChange
import com.financetracker.domain.splits.SplitGroup
import com.financetracker.domain.splits.SplitWorkspace
import com.financetracker.domain.transactions.formatTransactionDate
import com.financetracker.presentation.components.ArchiveBoxIcon
import com.financetracker.presentation.components.CheckCircleOutlineIcon
import com.financetracker.presentation.components.CloseSmallIcon
import com.financetracker.presentation.components.EditPencilIcon
import com.financetracker.presentation.components.FinanceAmount
import com.financetracker.presentation.components.FinanceBadge
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceMessage
import com.financetracker.presentation.components.PersonAddIcon
import com.financetracker.presentation.components.TransactionsReceiptIcon
import com.financetracker.presentation.components.TrashDeleteIcon
import com.financetracker.presentation.components.UsersGroupIcon
import com.financetracker.presentation.components.formatCurrencyAmount
import com.financetracker.presentation.theme.FinanceSpacing
import com.financetracker.presentation.theme.financeColors

/** Concept 2 — Friend details screen with centered hero, 3 quick-action tiles, and shared activity. */
@Composable
internal fun FriendDetailRoute(
    model: SplitsViewModel,
    friendId: String,
    onBack: () -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val data = state.data
    val friend = data?.friends?.firstOrNull { it.id == friendId }
    val busy = state.status == SplitStatus.Working
    val error = (state.status as? SplitStatus.Failed)?.message
    var editor by remember(friendId) { mutableStateOf<Editor?>(null) }
    var confirmDelete by remember(friendId) { mutableStateOf(false) }
    var deleteRequested by remember(friendId) { mutableStateOf(false) }

    LaunchedEffect(state.status) {
        if (state.status is SplitStatus.Saved) {
            if (deleteRequested) {
                deleteRequested = false
                model.dismissStatus()
                onBack()
            } else {
                editor = null
            }
        } else if (state.status is SplitStatus.Failed && deleteRequested) {
            deleteRequested = false
        }
    }

    DetailScaffold(title = "Friend details", onBack = onBack) {
        if (data == null || friend == null) {
            FinanceMessage("Friend not found.")
            return@DetailScaffold
        }
        error?.let { if (editor == null) FinanceMessage(it, error = true) }
        FriendHero(friend)
        QuickActionRow {
            QuickActionTile(
                modifier = Modifier.weight(1f),
                label = "Edit",
                icon = EditPencilIcon,
                container = MaterialTheme.colorScheme.primaryContainer,
                content = MaterialTheme.colorScheme.primary,
                enabled = !busy,
                onClick = { model.dismissStatus(); editor = Editor.Contact(friend) },
            )
            QuickActionTile(
                modifier = Modifier.weight(1f),
                label = if (friend.archived) "Restore" else "Archive",
                icon = ArchiveBoxIcon,
                container = MaterialTheme.colorScheme.surfaceContainer,
                content = MaterialTheme.colorScheme.onSurface,
                enabled = !busy,
                onClick = {
                    model.dismissStatus()
                    model.save(SplitChange.Contact(friend.id, archived = !friend.archived))
                },
            )
            QuickActionTile(
                modifier = Modifier.weight(1f),
                label = "Delete",
                icon = TrashDeleteIcon,
                container = MaterialTheme.colorScheme.errorContainer,
                content = MaterialTheme.colorScheme.error,
                enabled = !busy,
                onClick = { model.dismissStatus(); confirmDelete = true },
            )
        }
        FriendActivityCard(
            friend = friend,
            data = data,
            enabled = !busy,
            onOpenEditor = { next -> model.dismissStatus(); editor = next },
        )
    }

    if (confirmDelete && friend != null) {
        DeleteConfirmDialog(
            title = "Delete ${friend.name}?",
            body = "Unused friends are removed permanently. If ${friend.name} is in a group or has split history, archive them instead.",
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                deleteRequested = true
                model.save(SplitChange.DeleteFriend(friend.id))
            },
        )
    }
    if (data != null) editor?.let { selection ->
        EditSplitData(
            editor = selection,
            data = data,
            busy = busy,
            error = error,
            cancel = { if (!busy) editor = null },
            openEditor = { next -> model.dismissStatus(); editor = next },
            save = model::save,
            addFriend = { allocation -> model.dismissStatus(); editor = Editor.Contact(returnTo = allocation) },
        )
    }
}

/** Updated Concept 1 — Clean chat-style group timeline with tappable header navigating to Group details. */
@Composable
internal fun GroupChatRoute(
    model: SplitsViewModel,
    groupId: String,
    onBack: () -> Unit,
    onOpenDetails: () -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val data = state.data
    val group = data?.groups?.firstOrNull { it.id == groupId }
    val busy = state.status == SplitStatus.Working
    val error = (state.status as? SplitStatus.Failed)?.message
    var editor by remember(groupId) { mutableStateOf<Editor?>(null) }

    LaunchedEffect(state.status) {
        if (state.status is SplitStatus.Saved) editor = null
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                GroupChatHeader(group = group, onBack = onBack, onOpenDetails = onOpenDetails)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (data == null || group == null) {
                    Column(Modifier.padding(FinanceSpacing.medium)) {
                        FinanceMessage("Group not found.")
                    }
                    return@Column
                }
                error?.let {
                    if (editor == null) Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        FinanceMessage(it, error = true)
                    }
                }
                GroupTimelineFeed(
                    modifier = Modifier.weight(1f),
                    group = group,
                    data = data,
                    enabled = !busy,
                    onOpenEditor = { next -> model.dismissStatus(); editor = next },
                )
            }
        }
    }

    if (data != null) editor?.let { selection ->
        EditSplitData(
            editor = selection,
            data = data,
            busy = busy,
            error = error,
            cancel = { if (!busy) editor = null },
            openEditor = { next -> model.dismissStatus(); editor = next },
            save = model::save,
            addFriend = { allocation -> model.dismissStatus(); editor = Editor.Contact(returnTo = allocation) },
        )
    }
}

/** Concept 2-style Group details screen: hero, 4 quick-action tiles, Members card, and Transactions & settlements. */
@Composable
internal fun GroupDetailsRoute(
    model: SplitsViewModel,
    groupId: String,
    onBack: () -> Unit,
    onDeleted: () -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val data = state.data
    val group = data?.groups?.firstOrNull { it.id == groupId }
    val busy = state.status == SplitStatus.Working
    val error = (state.status as? SplitStatus.Failed)?.message
    var editor by remember(groupId) { mutableStateOf<Editor?>(null) }
    var confirmDelete by remember(groupId) { mutableStateOf(false) }
    var deleteRequested by remember(groupId) { mutableStateOf(false) }

    LaunchedEffect(state.status) {
        if (state.status is SplitStatus.Saved) {
            if (deleteRequested) {
                deleteRequested = false
                model.dismissStatus()
                onDeleted()
            } else {
                editor = null
            }
        } else if (state.status is SplitStatus.Failed && deleteRequested) {
            deleteRequested = false
        }
    }

    DetailScaffold(title = "Group details", onBack = onBack) {
        if (data == null || group == null) {
            FinanceMessage("Group not found.")
            return@DetailScaffold
        }
        error?.let { if (editor == null) FinanceMessage(it, error = true) }
        GroupHero(group)
        QuickActionRow {
            QuickActionTile(
                modifier = Modifier.weight(1f),
                label = "Add",
                icon = PersonAddIcon,
                container = MaterialTheme.colorScheme.primaryContainer,
                content = MaterialTheme.colorScheme.primary,
                enabled = !busy,
                onClick = { model.dismissStatus(); editor = Editor.GroupMembers(group) },
            )
            QuickActionTile(
                modifier = Modifier.weight(1f),
                label = "Edit",
                icon = EditPencilIcon,
                container = MaterialTheme.colorScheme.surfaceContainer,
                content = MaterialTheme.colorScheme.onSurface,
                enabled = !busy,
                onClick = { model.dismissStatus(); editor = Editor.Group(group) },
            )
            QuickActionTile(
                modifier = Modifier.weight(1f),
                label = if (group.archived) "Restore" else "Archive",
                icon = ArchiveBoxIcon,
                container = MaterialTheme.colorScheme.surfaceContainer,
                content = MaterialTheme.colorScheme.onSurface,
                enabled = !busy,
                onClick = {
                    model.dismissStatus()
                    model.save(SplitChange.Group(group.id, version = group.version, archived = !group.archived))
                },
            )
            QuickActionTile(
                modifier = Modifier.weight(1f),
                label = "Delete",
                icon = TrashDeleteIcon,
                container = MaterialTheme.colorScheme.errorContainer,
                content = MaterialTheme.colorScheme.error,
                enabled = !busy,
                onClick = { model.dismissStatus(); confirmDelete = true },
            )
        }
        GroupMembersCard(
            group = group,
            friends = data.friends,
            enabled = !busy,
            onAddClick = { model.dismissStatus(); editor = Editor.GroupMembers(group) },
            onRemoveMember = { friendId ->
                model.dismissStatus()
                model.save(SplitChange.GroupMembership(group.id, friendId, add = false))
            },
        )
        GroupLedgerCard(
            group = group,
            data = data,
            enabled = !busy,
            onOpenEditor = { next -> model.dismissStatus(); editor = next },
        )
    }

    if (confirmDelete && group != null) {
        DeleteConfirmDialog(
            title = "Delete ${group.name}?",
            body = "Empty groups are deleted permanently without deleting any friends. Groups with linked bills must be archived or unlinked first.",
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                deleteRequested = true
                model.save(SplitChange.DeleteGroup(group.id))
            },
        )
    }
    if (data != null) editor?.let { selection ->
        EditSplitData(
            editor = selection,
            data = data,
            busy = busy,
            error = error,
            cancel = { if (!busy) editor = null },
            openEditor = { next -> model.dismissStatus(); editor = next },
            save = model::save,
            addFriend = { allocation -> model.dismissStatus(); editor = Editor.Contact(returnTo = allocation) },
        )
    }
}

@Composable
private fun DetailScaffold(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = FinanceSpacing.small, vertical = FinanceSpacing.small),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Text(
                        title,
                        Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(
                    Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(
                        start = FinanceSpacing.medium,
                        end = FinanceSpacing.medium,
                        top = FinanceSpacing.small,
                        bottom = 32.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(FinanceSpacing.medium),
                ) { content() }
            }
        }
    }
}

@Composable
private fun FriendHero(friend: Friend) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val owed = primaryFriendBalance(friend)
    val badgeLabel = when {
        friend.archived -> "Archived"
        owed != null -> "Owes ${formatCurrencyAmount(owed.first, owed.second)}"
        else -> "All settled · ${formatCurrencyAmount("INR", "0.00")}"
    }
    val badgeBg = when {
        friend.archived -> MaterialTheme.colorScheme.surfaceContainer
        isDark -> financeColors.income.copy(alpha = 0.16f)
        else -> Color(0xFFEFFAF5)
    }
    val badgeFg = if (friend.archived) MaterialTheme.colorScheme.onSurfaceVariant else financeColors.income
    Column(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(68.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                friendInitials(friend.name),
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Text(
            friend.name,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Surface(shape = CircleShape, color = badgeBg) {
            Text(
                badgeLabel,
                Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = badgeFg,
            )
        }
    }
}

@Composable
private fun GroupHero(group: SplitGroup) {
    val statusText = when {
        group.archived -> "Archived · ${pluralize(group.billIds.size, "bill")}"
        group.status == GroupStatus.ACTIVE -> "Active · ${pluralize(group.billIds.size, "bill")}"
        group.status == GroupStatus.SETTLED -> "Settled · ${pluralize(group.billIds.size, "bill")}"
        else -> "Empty · ${pluralize(group.billIds.size, "bill")}"
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(68.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                UsersGroupIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp),
            )
        }
        Text(
            group.name,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
        )
        group.description?.takeIf { it.isNotBlank() }?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        FinanceBadge(statusText, if (group.status == GroupStatus.ACTIVE) financeColors.income else MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

@Composable
private fun QuickActionRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

@Composable
private fun QuickActionTile(
    modifier: Modifier,
    label: String,
    icon: ImageVector,
    container: Color,
    content: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier
            .heightIn(min = 68.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = container.copy(alpha = if (enabled) 1f else 0.5f),
    ) {
        Column(
            Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FriendActivityCard(
    friend: Friend,
    data: SplitWorkspace,
    enabled: Boolean,
    onOpenEditor: (Editor) -> Unit,
) {
    val bills = data.bills.filter { bill -> bill.shares.any { it.friendId == friend.id } }
    val events = data.events.filter { it.friendId == friend.id }.asReversed()
    val reversed = data.events.mapNotNull { it.reversesId }.toSet()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Shared activity", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
            if (bills.isEmpty() && events.isEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(CheckCircleOutlineIcon, null, tint = financeColors.income, modifier = Modifier.size(20.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("No active bills with ${friend.name}", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
                        Text(
                            "Split an expense from Transactions to see it here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                bills.forEach { bill ->
                    val share = bill.shares.first { it.friendId == friend.id }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(bill.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
                            Text(
                                formatCurrencyAmount(bill.currency, share.amount),
                                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            )
                        }
                        if (!bill.voided && share.outstanding != "0.00") {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${formatCurrencyAmount(bill.currency, share.outstanding)} owed",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = financeColors.settlement,
                                )
                                TextButton(
                                    onClick = { onOpenEditor(Editor.Receive(bill, share)) },
                                    enabled = enabled,
                                    contentPadding = PaddingValues(0.dp),
                                ) { Text("Record settlement") }
                            }
                        } else {
                            FinanceBadge(if (bill.voided) "Voided" else "Settled", financeColors.settlement)
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                }
                events.forEach { event ->
                    CashEventRow(event, data.friends, reversed, enabled) { onOpenEditor(Editor.Reverse(event)) }
                }
            }
        }
    }
}

@Composable
private fun GroupChatHeader(group: SplitGroup?, onBack: () -> Unit, onOpenDetails: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            if (group != null) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button, onClick = onOpenDetails)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(UsersGroupIcon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            group.name,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${pluralize(group.memberIds.size, "member")} · Tap for info",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Open group details",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private sealed interface TimelineItem {
    data class BillBubble(val bill: SplitBill) : TimelineItem
    data class EventPill(val event: CashEvent) : TimelineItem
}

@Composable
private fun GroupTimelineFeed(
    modifier: Modifier,
    group: SplitGroup,
    data: SplitWorkspace,
    enabled: Boolean,
    onOpenEditor: (Editor) -> Unit,
) {
    val billIds = remember(group.billIds) { group.billIds.toSet() }
    val bills = remember(data.bills, billIds) { data.bills.filter { it.id in billIds } }
    val events = remember(data.events, billIds) { data.events.filter { it.splitId != null && it.splitId in billIds } }
    val reversed = remember(data.events) { data.events.mapNotNull { it.reversesId }.toSet() }
    val items = remember(bills, events) {
        buildList {
            bills.forEach { add(TimelineItem.BillBubble(it)) }
            events.forEach { add(TimelineItem.EventPill(it)) }
        }
    }
    Column(modifier.fillMaxWidth()) {
        if (items.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer) {
                        Text(
                            "Group created",
                            Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(TransactionsReceiptIcon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                            }
                            Text("No bills in ${group.name} yet", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                            Text(
                                "Open any posted expense in Transactions to split it into ${group.name}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(items) { item ->
                    when (item) {
                        is TimelineItem.BillBubble -> GroupBillBubble(item.bill, data.friends, enabled, onOpenEditor)
                        is TimelineItem.EventPill -> GroupEventBubble(item.event, data.friends, reversed, enabled) {
                            onOpenEditor(Editor.Reverse(item.event))
                        }
                    }
                }
            }
        }
        Text(
            "Tap group header to manage members & settings",
            Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 16.dp),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun GroupBillBubble(
    bill: SplitBill,
    friends: List<Friend>,
    enabled: Boolean,
    onOpenEditor: (Editor) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(bill.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                Text(
                    formatCurrencyAmount(bill.currency, bill.gross),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                )
            }
            if (bill.voided) FinanceBadge("Voided", MaterialTheme.colorScheme.onSurfaceVariant)
            else {
                Text(
                    "Your share ${formatCurrencyAmount(bill.currency, bill.personal)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = financeColors.expense,
                )
                bill.shares.forEach { share ->
                    val name = friends.firstOrNull { it.id == share.friendId }?.name ?: "Friend"
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "$name · ${formatCurrencyAmount(bill.currency, share.amount)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (share.outstanding != "0.00") {
                            TextButton(
                                onClick = { onOpenEditor(Editor.Receive(bill, share)) },
                                enabled = enabled,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            ) { Text("Settle") }
                        } else {
                            FinanceBadge("Settled", financeColors.settlement)
                        }
                    }
                }
                if (bill.gross != bill.refunded) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { onOpenEditor(Editor.Allocation(bill = bill)) }, enabled = enabled, contentPadding = PaddingValues(0.dp)) {
                        Text("Edit split")
                    }
                    TextButton(onClick = { onOpenEditor(Editor.Refund(bill)) }, enabled = enabled, contentPadding = PaddingValues(0.dp)) {
                        Text("Refund")
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupEventBubble(
    event: CashEvent,
    friends: List<Friend>,
    reversed: Set<String>,
    enabled: Boolean,
    onReverse: () -> Unit,
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val bg = if (event.kind == CashKind.RECEIPT && event.id !in reversed) {
        if (isDark) financeColors.income.copy(alpha = 0.14f) else Color(0xFFEFFAF5)
    } else MaterialTheme.colorScheme.surfaceContainer
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = bg) {
        Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            CashEventRow(event, friends, reversed, enabled, onReverse)
        }
    }
}

@Composable
private fun GroupMembersCard(
    group: SplitGroup,
    friends: List<Friend>,
    enabled: Boolean,
    onAddClick: () -> Unit,
    onRemoveMember: (String) -> Unit,
) {
    val members = group.memberIds.mapNotNull { id -> friends.firstOrNull { it.id == id } }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Members (${members.size})", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                TextButton(onClick = onAddClick, enabled = enabled, contentPadding = PaddingValues(0.dp)) { Text("+ Add") }
            }
            if (members.isEmpty()) {
                Text("No members yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            members.forEach { member ->
                val owed = primaryFriendBalance(member)?.let { (c, a) -> formatCurrencyAmount(c, a) } ?: formatCurrencyAmount("INR", "0.00")
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(friendInitials(member.name), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(member.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
                        Text(owed, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(
                        onClick = { onRemoveMember(member.id) },
                        enabled = enabled,
                        modifier = Modifier.semantics { contentDescription = "Remove ${member.name}" },
                    ) {
                        Icon(CloseSmallIcon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupLedgerCard(
    group: SplitGroup,
    data: SplitWorkspace,
    enabled: Boolean,
    onOpenEditor: (Editor) -> Unit,
) {
    val billIdSet = group.billIds.toSet()
    val bills = data.bills.filter { it.id in billIdSet }
    val events = data.events.filter { it.splitId != null && it.splitId in billIdSet }.asReversed()
    val reversed = data.events.mapNotNull { it.reversesId }.toSet()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Transactions & settlements", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
            if (bills.isEmpty() && events.isEmpty()) {
                Text(
                    "No bills or settlements yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                group.totalOutstanding.toSortedMap().forEach { (currency, outstanding) ->
                    val gross = group.totalGross[currency] ?: "0.00"
                    FinanceAmount("Total", formatCurrencyAmount(currency, gross))
                    FinanceAmount("Outstanding", formatCurrencyAmount(currency, outstanding), financeColors.settlement)
                }
                bills.forEach { bill ->
                    GroupBillBubble(bill, data.friends, enabled, onOpenEditor)
                }
                if (events.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    events.forEach { event ->
                        CashEventRow(event, data.friends, reversed, enabled) { onOpenEditor(Editor.Reverse(event)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeleteConfirmDialog(title: String, body: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Delete") }
        },
    )
}
