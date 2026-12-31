package com.financetracker.presentation.splits

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.financetracker.domain.splits.CashEvent
import com.financetracker.domain.splits.CashKind
import com.financetracker.domain.splits.Friend
import com.financetracker.domain.splits.GroupStatus
import com.financetracker.domain.splits.SplitBill
import com.financetracker.domain.splits.SplitGroup
import com.financetracker.domain.splits.SplitWorkspace
import com.financetracker.domain.transactions.formatTransactionDate
import com.financetracker.presentation.components.ArrowDownLeftIcon
import com.financetracker.presentation.components.ArrowUpRightIcon
import com.financetracker.presentation.components.CheckCircleOutlineIcon
import com.financetracker.presentation.components.FinanceAmount
import com.financetracker.presentation.components.FinanceBadge
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.MoreHorizontalIcon
import com.financetracker.presentation.components.UsersGroupIcon
import com.financetracker.presentation.components.formatCurrencyAmount
import com.financetracker.presentation.theme.financeColors

/** Side-by-side Option 3 balance bento tiles: Owed to you and You owe. */
@Composable
internal fun BalanceBentoRow(friends: List<Friend>) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val owedMap = remember(friends) { owedByCurrency(friends) }
    val primaryOwed = if (owedMap.isEmpty()) formatCurrencyAmount("INR", "0.00") else {
        owedMap.entries.first().let { (code, amount) -> formatCurrencyAmount(code, amount) }
    }
    val extraOwed = if (owedMap.size > 1) {
        owedMap.entries.drop(1).joinToString(" · ") { (code, amount) -> formatCurrencyAmount(code, amount) }
    } else null

    val mintBg = if (isDark) financeColors.income.copy(alpha = 0.14f) else Color(0xFFEFFAF5)
    val mintBorder = if (isDark) financeColors.income.copy(alpha = 0.30f) else Color(0xFFCDEEE0)
    val slateBg = MaterialTheme.colorScheme.surfaceContainer
    val slateBorder = MaterialTheme.colorScheme.outlineVariant

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BentoBalanceTile(
            modifier = Modifier.weight(1f),
            label = "Owed to you",
            value = primaryOwed,
            extra = extraOwed,
            icon = ArrowDownLeftIcon,
            background = mintBg,
            border = mintBorder,
            iconTint = financeColors.income,
            valueColor = financeColors.income,
        )
        BentoBalanceTile(
            modifier = Modifier.weight(1f),
            label = "You owe",
            value = formatCurrencyAmount("INR", "0.00"),
            extra = null,
            icon = ArrowUpRightIcon,
            background = slateBg,
            border = slateBorder,
            iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
            valueColor = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun BentoBalanceTile(
    modifier: Modifier,
    label: String,
    value: String,
    extra: String?,
    icon: ImageVector,
    background: Color,
    border: Color,
    iconTint: Color,
    valueColor: Color,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = background,
        border = BorderStroke(1.dp, border),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.size(30.dp).clip(CircleShape).background(iconTint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(16.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    value,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = valueColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (extra != null) {
                    Text(
                        extra,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = valueColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Horizontally scrollable People Rail with dashed + Add trigger, active friends, and manage action. */
@Composable
internal fun FriendsRail(
    friends: List<Friend>,
    enabled: Boolean,
    onAddFriend: () -> Unit,
    onFriendClick: (Friend) -> Unit,
    onManageAll: () -> Unit,
) {
    val active = remember(friends) { friends.filter { !it.archived } }
    Text("Friends", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(vertical = 2.dp),
    ) {
        item(key = "add-friend") {
            AddFriendAvatarButton(enabled = enabled, onClick = onAddFriend)
        }
        items(active, key = { it.id }) { friend ->
            FriendAvatarItem(friend = friend, enabled = enabled, onClick = { onFriendClick(friend) })
        }
        if (shouldShowAllFriendsButton(friends)) {
            item(key = "manage-friends") {
                ManageFriendsButton(enabled = enabled, onClick = onManageAll)
            }
        }
    }
}

@Composable
private fun AddFriendAvatarButton(enabled: Boolean, onClick: () -> Unit) {
    val strokeColor = MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier
            .width(60.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Add friend" },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(52.dp)) {
                drawCircle(
                    color = strokeColor.copy(alpha = if (enabled) 0.9f else 0.4f),
                    style = Stroke(
                        width = 1.6.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
                    ),
                )
            }
            Icon(
                Icons.Default.Add,
                contentDescription = null,
                tint = strokeColor.copy(alpha = if (enabled) 1f else 0.4f),
                modifier = Modifier.size(22.dp),
            )
        }
        Text("Add", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun FriendAvatarItem(friend: Friend, enabled: Boolean, onClick: () -> Unit) {
    val owed = remember(friend) { primaryFriendBalance(friend) }
    val showDot = owed != null
    val subtext = owed?.let { (code, amount) -> formatCurrencyAmount(code, amount) }
        ?: formatCurrencyAmount("INR", "0.00")
    Column(
        modifier = Modifier
            .width(64.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.size(52.dp)) {
            Box(
                Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    friendInitials(friend.name),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            if (showDot) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .size(13.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.background)
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(financeColors.income),
                )
            }
        }
        Text(
            friend.name,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            subtext,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = if (showDot) financeColors.income else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ManageFriendsButton(enabled: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(60.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Manage all friends" },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                MoreHorizontalIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
        Text("All", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Header + sleek white rounded group cards for active/empty/archived split groups. */
@Composable
internal fun SplitGroupsSection(
    groups: List<SplitGroup>,
    enabled: Boolean,
    onNewGroup: () -> Unit,
    onOpenGroup: (SplitGroup) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Split groups", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        FilledTonalButton(
            onClick = onNewGroup,
            enabled = enabled,
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
            modifier = Modifier.heightIn(min = 38.dp),
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("New group", style = MaterialTheme.typography.labelLarge)
        }
    }
    if (groups.isEmpty()) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("No active split groups", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Organize shared bills for trips, flatmates, or events together.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onNewGroup, enabled = enabled, contentPadding = PaddingValues(0.dp)) {
                    Text("Create group")
                }
            }
        }
    } else {
        groups.forEach { group ->
            SplitGroupCard(group = group, enabled = enabled, onClick = { onOpenGroup(group) })
        }
    }
}

@Composable
private fun SplitGroupCard(
    group: SplitGroup,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val statusLabel = when {
        group.archived -> "Archived"
        group.status == GroupStatus.ACTIVE -> "Active"
        else -> "Empty"
    }
    val statusColor = when {
        group.archived -> MaterialTheme.colorScheme.onSurfaceVariant
        group.status == GroupStatus.ACTIVE -> financeColors.income
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        UsersGroupIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            group.name,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        FinanceBadge(statusLabel, statusColor)
                    }
                    Text(
                        "${pluralize(group.memberIds.size, "member")} · ${pluralize(group.billIds.size, "bill")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Open ${group.name}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (group.totalOutstanding.isNotEmpty()) {
                group.totalOutstanding.toSortedMap().forEach { (currency, outstanding) ->
                    val gross = group.totalGross[currency] ?: "0.00"
                    Text(
                        "Total ${formatCurrencyAmount(currency, gross)} · Outstanding ${formatCurrencyAmount(currency, outstanding)}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Compact Option 3 empty card shown when there are no settled groups or recorded settlements. */
@Composable
internal fun EmptySettlementCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(38.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    CheckCircleOutlineIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "No settlements recorded yet",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    "Settled groups and repayments appear here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Expandable card representing a fully settled split group inside Settlement history. */
@Composable
internal fun SettledGroupCard(
    group: SplitGroup,
    data: SplitWorkspace,
    reversed: Set<String>,
    enabled: Boolean,
    onReverse: (CashEvent) -> Unit,
) {
    var expanded by remember(group.id) { mutableStateOf(false) }
    val members = group.memberIds.mapNotNull { id -> data.friends.firstOrNull { it.id == id }?.name }
    val billIdSet = group.billIds.toSet()
    val linkedBills = data.bills.filter { it.id in billIdSet }
    val linkedEvents = data.events.filter { it.splitId != null && it.splitId in billIdSet }.asReversed()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(group.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                    FinanceBadge("Settled", financeColors.settlement)
                }
                val settledDate = group.settledAt?.let { " · Settled ${formatTransactionDate(it)}" }.orEmpty()
                Text(
                    "${pluralize(group.memberIds.size, "member")} · ${pluralize(group.billIds.size, "bill")}$settledDate",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                group.totalGross.toSortedMap().forEach { (currency, gross) ->
                    FinanceAmount("Total settled", formatCurrencyAmount(currency, gross), financeColors.settlement)
                }
                Text(
                    if (expanded) "Hide details" else "View details",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (expanded) {
                HorizontalDivider()
                Text(
                    "Members: ${if (members.isEmpty()) "None" else members.joinToString(", ")}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                linkedBills.forEach { bill ->
                    Text(
                        "${bill.name} · ${formatCurrencyAmount(bill.currency, bill.gross)}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                linkedEvents.forEach { event ->
                    CashEventRow(event, data.friends, reversed, enabled) { onReverse(event) }
                }
            }
        }
    }
}

/** Shared single row for cash receipt, reversal, and refund history. */
@Composable
internal fun CashEventRow(
    event: CashEvent,
    friends: List<Friend>,
    reversed: Set<String>,
    enabled: Boolean,
    onReverse: () -> Unit,
) {
    val label = when (event.kind) {
        CashKind.RECEIPT -> if (event.id in reversed) "Reversed receipt" else "Receipt"
        CashKind.REVERSAL -> "Receipt reversal"
        CashKind.REFUND -> "Merchant refund"
    }
    val friend = friends.firstOrNull { it.id == event.friendId }?.name
    val name = if (friend == null) label else "$friend · $label"
    Column(Modifier.fillMaxWidth()) {
        Text(
            "$name · ${formatCurrencyAmount(event.currency, event.amount)} · ${formatTransactionDate(event.date)}",
            style = MaterialTheme.typography.bodyMedium,
        )
        if (event.kind == CashKind.RECEIPT && event.id !in reversed) {
            TextButton(onClick = onReverse, enabled = enabled, contentPadding = PaddingValues(0.dp)) {
                Text("Reverse receipt")
            }
        }
    }
}

/** Polished Friends bottom sheet with ACTIVE and ARCHIVED avatar rows opening Friend details. */
@Composable
internal fun FriendManagementContent(
    friends: List<Friend>,
    enabled: Boolean,
    onAddFriend: () -> Unit,
    onSelectFriend: (Friend) -> Unit,
) {
    val active = remember(friends) { friends.filter { !it.archived } }
    val archived = remember(friends) { friends.filter { it.archived } }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Friends",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
        )
        FilledTonalButton(
            onClick = onAddFriend,
            enabled = enabled,
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
            modifier = Modifier.heightIn(min = 38.dp),
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Add", style = MaterialTheme.typography.labelLarge)
        }
    }
    if (friends.isEmpty()) {
        Text(
            "No friends added yet.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    if (active.isNotEmpty()) {
        Text(
            "ACTIVE",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        active.forEach { friend ->
            FriendSheetRow(friend = friend, enabled = enabled, onClick = { onSelectFriend(friend) })
        }
    }
    if (active.isNotEmpty() && archived.isNotEmpty()) {
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.padding(vertical = 4.dp),
        )
    }
    if (archived.isNotEmpty()) {
        Text(
            "ARCHIVED",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        archived.forEach { friend ->
            FriendSheetRow(friend = friend, enabled = enabled, onClick = { onSelectFriend(friend) })
        }
    }
}

@Composable
private fun FriendSheetRow(friend: Friend, enabled: Boolean, onClick: () -> Unit) {
    val owed = remember(friend) { primaryFriendBalance(friend) }
    val avatarBg = if (friend.archived) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val avatarFg = if (friend.archived) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(38.dp).clip(CircleShape).background(avatarBg),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                friendInitials(friend.name),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = avatarFg,
            )
        }
        Text(
            friend.name,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = if (friend.archived) FontWeight.Normal else FontWeight.SemiBold,
            ),
            color = if (friend.archived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (friend.archived) {
            FinanceBadge("Archived", MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (owed != null) {
            Text(
                "Owes ${formatCurrencyAmount(owed.first, owed.second)}",
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = financeColors.income,
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(financeColors.income))
                Text(
                    formatCurrencyAmount("INR", "0.00"),
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "Open ${friend.name}",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Read-and-act content displayed inside the View group bottom sheet. */
@Composable
internal fun GroupDetailContent(
    group: SplitGroup,
    data: SplitWorkspace,
    reversed: Set<String>,
    enabled: Boolean,
    onMembers: () -> Unit,
    onEditBill: (SplitBill) -> Unit,
    onRefundBill: (SplitBill) -> Unit,
    onReceive: (SplitBill, com.financetracker.domain.splits.Share) -> Unit,
    onReverse: (CashEvent) -> Unit,
) {
    val members = group.memberIds.mapNotNull { id -> data.friends.firstOrNull { it.id == id }?.name }
    val billIdSet = group.billIds.toSet()
    val bills = data.bills.filter { it.id in billIdSet }
    val events = data.events.filter { it.splitId != null && it.splitId in billIdSet }.asReversed()
    Text(
        "Members: ${if (members.isEmpty()) "No members yet" else members.joinToString(", ")}",
        style = MaterialTheme.typography.bodyMedium,
    )
    TextButton(onClick = onMembers, enabled = enabled, contentPadding = PaddingValues(0.dp)) { Text("Manage members") }
    group.totalOutstanding.toSortedMap().forEach { (currency, outstanding) ->
        val gross = group.totalGross[currency] ?: "0.00"
        FinanceAmount("Total", formatCurrencyAmount(currency, gross))
        FinanceAmount("Outstanding", formatCurrencyAmount(currency, outstanding), financeColors.settlement)
    }
    if (bills.isEmpty()) {
        Text(
            "No bills assigned to this group yet. Open any posted expense in Transactions to split it into ${group.name}.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        HorizontalDivider()
        Text("Bills", style = MaterialTheme.typography.titleMedium)
        bills.forEach { bill ->
            FinanceCard {
                Text(bill.name, style = MaterialTheme.typography.titleMedium)
                FinanceAmount("Original payment", formatCurrencyAmount(bill.currency, bill.gross))
                if (bill.voided) Text("Voided")
                else {
                    FinanceAmount("Your share", formatCurrencyAmount(bill.currency, bill.personal), financeColors.expense)
                    if (bill.gross != bill.refunded) FlowRow {
                        TextButton(onClick = { onEditBill(bill) }, enabled = enabled) { Text("Edit allocation") }
                        TextButton(onClick = { onRefundBill(bill) }, enabled = enabled) { Text("Record refund") }
                    }
                }
                bill.shares.forEach { share ->
                    val name = data.friends.firstOrNull { it.id == share.friendId }?.name ?: "Friend"
                    Text("$name · ${formatCurrencyAmount(bill.currency, share.amount)} allocated",
                        style = MaterialTheme.typography.bodyMedium)
                    if (!bill.voided && share.outstanding != "0.00") {
                        TextButton(onClick = { onReceive(bill, share) }, enabled = enabled) { Text("Record settlement") }
                    } else if (!bill.voided) {
                        FinanceBadge("Settled", financeColors.settlement)
                    }
                }
            }
        }
    }
    if (events.isNotEmpty()) {
        HorizontalDivider()
        Text("Activity", style = MaterialTheme.typography.titleMedium)
        events.forEach { event ->
            CashEventRow(event, data.friends, reversed, enabled) { onReverse(event) }
        }
    }
    Spacer(Modifier.height(4.dp))
}
