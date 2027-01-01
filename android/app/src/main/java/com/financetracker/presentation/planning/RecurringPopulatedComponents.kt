package com.financetracker.presentation.planning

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.financetracker.domain.planning.RecurringPayment
import com.financetracker.domain.planning.RecurringRule
import com.financetracker.domain.planning.ReminderPreferences
import com.financetracker.presentation.components.BellOutlineIcon
import com.financetracker.presentation.components.CancelCircleOutlineIcon
import com.financetracker.presentation.components.EditPencilIcon
import com.financetracker.presentation.components.HistoryClockIcon
import com.financetracker.presentation.components.PauseCircleOutlineIcon
import com.financetracker.presentation.components.PlayCircleOutlineIcon
import com.financetracker.presentation.components.RecurringRepeatIcon
import com.financetracker.presentation.components.SlidersTuneIcon
import com.financetracker.presentation.components.formatCurrencyAmount
import com.financetracker.presentation.theme.financeColors
import com.financetracker.presentation.transactions.iconForCategoryId
import java.time.LocalDate

/** Compact indigo-tinted bill reminders banner with preferences trigger, permission CTA, and active alerts. */
@Composable
internal fun RecurringRemindersBanner(
    preferences: ReminderPreferences,
    notificationsGranted: Boolean,
    reminders: List<RecurringPayment>,
    saving: Boolean,
    onOpenPreferences: () -> Unit,
    onRequestPermission: () -> Unit,
    onDismissReminder: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.primaryContainer,
        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.22f)),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier.size(36.dp).clip(CircleShape).background(colors.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = BellOutlineIcon,
                        contentDescription = null,
                        tint = colors.onPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = "Bill reminders",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onPrimaryContainer,
                    )
                    Text(
                        text = reminderBannerStatus(preferences, notificationsGranted),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onOpenPreferences) {
                    Icon(
                        imageVector = SlidersTuneIcon,
                        contentDescription = "Reminder preferences",
                        tint = colors.onPrimaryContainer,
                    )
                }
                if (!notificationsGranted) {
                    Button(
                        onClick = onRequestPermission,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 36.dp),
                    ) {
                        Text(
                            text = "Allow",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        )
                    }
                }
            }
            if (reminders.isNotEmpty()) {
                HorizontalDivider(color = colors.primary.copy(alpha = 0.16f))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    reminders.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "${item.name} · ${item.due}",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = colors.onPrimaryContainer,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            TextButton(
                                onClick = { onDismissReminder(item.id) },
                                enabled = !saving,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text("Dismiss", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Two-column Bento KPI row summarizing upcoming totals per currency and schedule counts. */
@Composable
internal fun RecurringBentoRow(summary: RecurringBentoSummary) {
    val colors = MaterialTheme.colorScheme
    val duePrimary = summary.dueTotals.firstOrNull()?.formattedAmount ?: formatCurrencyAmount("INR", "0.00")
    val dueExtra = summary.dueTotals.drop(1).takeIf { it.isNotEmpty() }
        ?.joinToString(" · ") { it.formattedAmount }
    val expectedLabel = if (summary.expectedCount == 1) "1 expected payment" else "${summary.expectedCount} expected payments"
    val scheduleDetail = buildString {
        append("${summary.pausedCount} paused")
        summary.singleCurrencyMonthlyTotal?.let { append(" · Monthly ${it.formattedAmount}") }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RecurringBentoTile(
            modifier = Modifier.weight(1f),
            icon = Icons.Default.DateRange,
            label = "Due this month",
            value = duePrimary,
            extra = dueExtra,
            caption = expectedLabel,
            background = colors.primaryContainer,
            border = colors.primary.copy(alpha = 0.22f),
            iconTint = colors.onPrimaryContainer,
            valueColor = colors.onPrimaryContainer,
        )
        RecurringBentoTile(
            modifier = Modifier.weight(1f),
            icon = RecurringRepeatIcon,
            label = "Active schedules",
            value = "${summary.activeCount} active",
            extra = null,
            caption = scheduleDetail,
            background = colors.surface,
            border = colors.outlineVariant,
            iconTint = colors.onSurfaceVariant,
            valueColor = colors.onSurface,
        )
    }
}

@Composable
private fun RecurringBentoTile(
    modifier: Modifier,
    icon: ImageVector,
    label: String,
    value: String,
    extra: String?,
    caption: String,
    background: Color,
    border: Color,
    iconTint: Color,
    valueColor: Color,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = background,
        border = BorderStroke(1.dp, border),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(16.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = value,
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
                    text = extra,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = valueColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Section header with a subtle count pill on the right. */
@Composable
internal fun RecurringSectionHeader(title: String, badgeText: String) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = colors.onBackground,
        )
        Surface(shape = RoundedCornerShape(50), color = colors.secondaryContainer) {
            Text(
                text = badgeText,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSecondaryContainer,
            )
        }
    }
}

/** Card for an expected recurring payment with monogram badge, urgency pill, and tonal confirm CTA. */
@Composable
internal fun RecurringExpectedPaymentCard(
    item: RecurringPayment,
    today: LocalDate,
    onConfirm: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val urgency = paymentUrgency(item, today)
    val footerText = when {
        item.error != null -> item.error
        item.attempts > 0 -> "Confirmation attempts: ${item.attempts}"
        item.status == "CONFIRMED" -> "Confirmed"
        else -> "Pending confirmation"
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(colors.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = paymentMonogram(item.name),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.primary,
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Due ${item.due}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                        if (urgency != null) {
                            val pillBg = when (urgency) {
                                PaymentUrgency.OVERDUE -> colors.errorContainer
                                PaymentUrgency.DUE_SOON -> if (isDark) financeColors.warning.copy(alpha = 0.2f)
                                else Color(0xFFFDF4E7)
                            }
                            val pillFg = when (urgency) {
                                PaymentUrgency.OVERDUE -> colors.error
                                PaymentUrgency.DUE_SOON -> financeColors.warning
                            }
                            Surface(shape = RoundedCornerShape(50), color = pillBg) {
                                Text(
                                    text = urgency.label,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = pillFg,
                                )
                            }
                        }
                    }
                }
                Text(
                    text = formatCurrencyAmount(item.currency, item.amount),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = colors.onSurface,
                    maxLines = 1,
                )
            }
            HorizontalDivider(color = colors.surfaceVariant)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = footerText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (item.error != null) colors.error else colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                FilledTonalButton(
                    onClick = onConfirm,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.heightIn(min = 38.dp),
                ) {
                    Text(
                        text = "Confirm payment",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Single grouped container card displaying recurring schedule rows separated by hairline dividers. */
@Composable
internal fun RecurringSchedulesGroupCard(
    rules: List<RecurringRule>,
    onSelectRule: (RecurringRule) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            rules.forEachIndexed { index, rule ->
                RecurringScheduleRow(rule = rule, onClick = { onSelectRule(rule) })
                if (index < rules.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 68.dp, end = 16.dp),
                        thickness = 0.75.dp,
                        color = colors.surfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun RecurringScheduleRow(rule: RecurringRule, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val statusColor = scheduleStatusColor(rule.status)
    val statusLabel = humanizeEnumLabel(rule.status)
    val icon = iconForCategoryId(resolveScheduleCategoryId(rule))
    val subtitle = scheduleRowSubtitle(rule)
    val amountText = formatCurrencyAmount(rule.currency, rule.amount)
    val iconBg = if (rule.status == "ACTIVE") colors.primaryContainer else colors.secondaryContainer
    val iconTint = if (rule.status == "ACTIVE") colors.primary else colors.onSecondaryContainer

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .semantics {
                contentDescription = "${rule.name}, $subtitle, $amountText, $statusLabel. Open actions."
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(CircleShape).background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = rule.name,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = amountText,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = colors.onSurface,
                maxLines = 1,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(statusColor))
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = statusColor,
                    maxLines = 1,
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Modal bottom sheet displaying schedule summary, metadata pills, and lifecycle actions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecurringScheduleActionsSheet(
    rule: RecurringRule,
    accountLabel: String,
    preferences: ReminderPreferences,
    busy: Boolean,
    onDismiss: () -> Unit,
    onHistory: () -> Unit,
    onEdit: () -> Unit,
    onToggleStatus: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val statusColor = scheduleStatusColor(rule.status)
    val statusBg = if (rule.status == "ACTIVE") {
        statusColor.copy(alpha = 0.14f)
    } else {
        colors.secondaryContainer
    }
    val reminderLabel = scheduleReminderLabel(rule, preferences)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = colors.surface,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier.size(44.dp).clip(CircleShape).background(colors.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = iconForCategoryId(resolveScheduleCategoryId(rule)),
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = rule.name,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${humanizeEnumLabel(rule.frequency)} · $accountLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = formatCurrencyAmount(rule.currency, rule.amount),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.onSurface,
                    )
                    Surface(shape = RoundedCornerShape(50), color = statusBg) {
                        Text(
                            text = humanizeEnumLabel(rule.status),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = statusColor,
                        )
                    }
                }
            }
            if (!rule.nextDue.isNullOrBlank() || reminderLabel != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    rule.nextDue?.takeIf(String::isNotBlank)?.let {
                        ScheduleMetaPill(Icons.Default.DateRange, "Next due: $it")
                    }
                    reminderLabel?.let {
                        ScheduleMetaPill(BellOutlineIcon, it)
                    }
                }
            }
            HorizontalDivider(color = colors.surfaceVariant)
            Column(modifier = Modifier.fillMaxWidth()) {
                SheetActionRow(
                    icon = HistoryClockIcon,
                    title = "Payment history",
                    subtitle = "View confirmed occurrences",
                    showChevron = true,
                    onClick = onHistory,
                )
                if (rule.status != "CANCELLED") {
                    val active = rule.status == "ACTIVE"
                    SheetActionRow(
                        icon = EditPencilIcon,
                        title = "Edit schedule",
                        subtitle = "Amount, dates, category, or reminder",
                        showChevron = true,
                        enabled = !busy,
                        onClick = onEdit,
                    )
                    SheetActionRow(
                        icon = if (active) PauseCircleOutlineIcon else PlayCircleOutlineIcon,
                        title = if (active) "Pause schedule" else "Resume schedule",
                        subtitle = if (active) "Temporarily stop expected payments" else "Generate upcoming payments again",
                        enabled = !busy,
                        onClick = { onToggleStatus(if (active) "PAUSED" else "ACTIVE") },
                    )
                    Spacer(Modifier.height(4.dp))
                    HorizontalDivider(color = colors.surfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    SheetActionRow(
                        icon = CancelCircleOutlineIcon,
                        title = "Cancel schedule",
                        subtitle = "Retains confirmed payments and history",
                        destructive = true,
                        enabled = !busy,
                        onClick = onCancel,
                    )
                }
            }
        }
    }
}

@Composable
private fun ScheduleMetaPill(icon: ImageVector, label: String) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(50), color = colors.surfaceContainer) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(14.dp))
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    showChevron: Boolean = false,
    destructive: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val alpha = if (enabled) 1f else 0.45f
    val fg = (if (destructive) colors.error else colors.onSurface).copy(alpha = alpha)
    val iconTint = (if (destructive) colors.error else colors.onSurfaceVariant).copy(alpha = alpha)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = if (destructive) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = fg,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant.copy(alpha = alpha),
            )
        }
        if (showChevron) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.onSurfaceVariant.copy(alpha = 0.7f * alpha),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun scheduleStatusColor(status: String): Color = when (status) {
    "ACTIVE" -> financeColors.income
    "PAUSED" -> financeColors.warning
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}
