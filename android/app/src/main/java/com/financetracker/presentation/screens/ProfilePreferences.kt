package com.financetracker.presentation.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.R
import com.financetracker.presentation.accounts.AccountsViewModel
import com.financetracker.presentation.components.CheckSmallIcon
import com.financetracker.presentation.components.FinanceMessage
import com.financetracker.presentation.components.InboxTrayIcon
import com.financetracker.presentation.components.MailOutlineIcon
import com.financetracker.presentation.components.SettingsGroupCard
import com.financetracker.presentation.components.SettingsGroupDivider
import com.financetracker.presentation.components.SettingsGroupRow
import com.financetracker.presentation.components.SettingsSectionHeader
import com.financetracker.presentation.components.SettingsStatusPill
import com.financetracker.presentation.components.SignOutIcon
import com.financetracker.presentation.theme.FinanceSpacing
import com.financetracker.presentation.theme.FinanceTheme
import com.financetracker.presentation.theme.financeColors

internal enum class Appearance(val label: String) {
    SYSTEM("System"), LIGHT("Light"), DARK("Dark");

    companion object {
        fun fromPreference(value: String?): Appearance = entries.firstOrNull { it.name == value } ?: SYSTEM
    }
}

/** Semantic tone for the compact Gmail status badge displayed directly on Settings. */
internal enum class GmailBadgeTone { Warning, Positive, Neutral }

internal data class GmailSettingsBadge(val label: String, val tone: GmailBadgeTone)

/** Maps raw backend Gmail connection status to a concise Settings badge, or null if quiet. */
internal fun gmailSettingsBadge(status: String?): GmailSettingsBadge? = when (status) {
    "reauthorization_required" -> GmailSettingsBadge("Reconnect", GmailBadgeTone.Warning)
    "connected" -> GmailSettingsBadge("Connected", GmailBadgeTone.Positive)
    "revocation_pending" -> GmailSettingsBadge("Pending", GmailBadgeTone.Neutral)
    else -> null
}

/** Formats the inline device sync footer line and whether tapping it should open Transactions. */
internal fun syncStatusSummary(pendingCount: Int): Pair<String, Boolean> = when {
    pendingCount <= 0 -> "All changes synced on this device" to false
    pendingCount == 1 -> "1 change waiting to sync · Open" to true
    else -> "$pendingCount changes waiting to sync · Open" to true
}

/** Display metadata for the Settings "Rescan SMS inbox" row. */
internal data class SmsRescanRowState(
    val subtitle: String,
    val badge: GmailSettingsBadge?,
    val enabled: Boolean,
)

/** Maps auth, scan activity, OS permission, and last result into concise SMS rescan row copy. */
internal fun smsRescanRowState(
    signedIn: Boolean,
    scanning: Boolean,
    hasReadSms: Boolean,
    lastSummary: String?,
): SmsRescanRowState = when {
    !signedIn -> SmsRescanRowState(
        subtitle = "Sign in to scan bank SMS alerts",
        badge = null,
        enabled = false,
    )
    scanning -> SmsRescanRowState(
        subtitle = "Scanning SMS inbox…",
        badge = GmailSettingsBadge("Scanning", GmailBadgeTone.Neutral),
        enabled = false,
    )
    !hasReadSms -> SmsRescanRowState(
        subtitle = "Allow SMS access to scan bank alerts",
        badge = GmailSettingsBadge("Permission off", GmailBadgeTone.Warning),
        enabled = true,
    )
    !lastSummary.isNullOrBlank() -> SmsRescanRowState(
        subtitle = lastSummary,
        badge = null,
        enabled = true,
    )
    else -> SmsRescanRowState(
        subtitle = "Scan last 7 days on this device",
        badge = null,
        enabled = true,
    )
}

/**
 * Renders the Soft Grouped List Settings content with 1-tap access to Accounts,
 * Gmail connection, Rescan SMS inbox, Auto-scan incoming SMS, Sign out, and an inline
 * device sync status footer.
 */
@Composable
internal fun ProfilePreferences(
    model: AccountsViewModel,
    appearance: Appearance,
    onAppearance: (Appearance) -> Unit,
    onAccounts: () -> Unit,
    onGmail: () -> Unit = {},
    onRescanSms: () -> Unit = {},
    onToggleAutoScanSms: (Boolean) -> Unit = {},
    onOpenTransactions: () -> Unit = {},
    gmailStatus: String? = null,
    pendingSyncCount: Int = 0,
    smsScanning: Boolean = false,
    smsReadPermitted: Boolean = false,
    smsReceivePermitted: Boolean = false,
    smsAutoScanEnabled: Boolean = false,
    smsLastSummary: String? = null,
) {
    val state by model.state.collectAsStateWithLifecycle()
    SettingsContent(
        signedIn = state.signedIn,
        restoring = state.restoring,
        busy = state.busy,
        error = state.error,
        appearance = appearance,
        gmailStatus = gmailStatus,
        pendingSyncCount = pendingSyncCount,
        smsScanning = smsScanning,
        smsReadPermitted = smsReadPermitted,
        smsReceivePermitted = smsReceivePermitted,
        smsAutoScanEnabled = smsAutoScanEnabled,
        smsLastSummary = smsLastSummary,
        onAppearance = onAppearance,
        onAccounts = onAccounts,
        onGmail = onGmail,
        onRescanSms = onRescanSms,
        onToggleAutoScanSms = onToggleAutoScanSms,
        onOpenTransactions = onOpenTransactions,
        onSignOut = model::signOut,
    )
}

/** Stateless Settings screen body shared by the live route and Compose previews. */
@Composable
internal fun SettingsContent(
    signedIn: Boolean,
    restoring: Boolean,
    busy: Boolean,
    error: String?,
    appearance: Appearance,
    gmailStatus: String?,
    pendingSyncCount: Int,
    onAppearance: (Appearance) -> Unit,
    onAccounts: () -> Unit,
    onGmail: () -> Unit,
    onOpenTransactions: () -> Unit,
    onSignOut: () -> Unit,
    smsScanning: Boolean = false,
    smsReadPermitted: Boolean = false,
    smsReceivePermitted: Boolean = false,
    smsAutoScanEnabled: Boolean = false,
    smsLastSummary: String? = null,
    onRescanSms: () -> Unit = {},
    onToggleAutoScanSms: (Boolean) -> Unit = {},
) {
    val accountTitle = when {
        restoring -> stringResource(R.string.settings_restoring_title)
        signedIn -> stringResource(R.string.settings_signed_in_title)
        else -> stringResource(R.string.settings_not_signed_in_title)
    }
    val accountSubtitle = if (signedIn) {
        stringResource(R.string.settings_manage_profile_hint)
    } else {
        stringResource(R.string.settings_sign_in_hint)
    }
    val avatarDesc = stringResource(R.string.settings_initials_cd)

    Column(verticalArrangement = Arrangement.spacedBy(FinanceSpacing.small)) {
        SettingsSectionHeader(stringResource(R.string.settings_section_account))
        SettingsGroupCard {
            SettingsGroupRow(
                title = accountTitle,
                subtitle = accountSubtitle,
                leadingContent = {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .semantics { contentDescription = avatarDesc },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (signedIn) {
                            Text(
                                text = "TS",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                },
                onClick = onAccounts,
            )
            error?.let {
                Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
                    FinanceMessage(it, error = true)
                }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(FinanceSpacing.small)) {
        SettingsSectionHeader(stringResource(R.string.settings_section_appearance))
        AppearanceSegmentedControl(
            selected = appearance,
            onSelect = onAppearance,
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(FinanceSpacing.small)) {
        SettingsSectionHeader(stringResource(R.string.settings_section_connections_sync))
        val gmailBadge = gmailSettingsBadge(gmailStatus)
        val smsRow = smsRescanRowState(
            signedIn = signedIn,
            scanning = smsScanning,
            hasReadSms = smsReadPermitted,
            lastSummary = smsLastSummary,
        )
        val autoScanSubtitle = if (smsReadPermitted && !smsReceivePermitted && smsAutoScanEnabled) {
            stringResource(R.string.settings_sms_auto_scan_subtitle_daily)
        } else {
            stringResource(R.string.settings_sms_auto_scan_subtitle)
        }
        SettingsGroupCard {
            SettingsGroupRow(
                title = stringResource(R.string.gmail_connection),
                subtitle = stringResource(R.string.settings_gmail_subtitle),
                leadingIcon = MailOutlineIcon,
                trailingBadge = gmailBadge?.let { badge ->
                    {
                        val (bg, fg) = when (badge.tone) {
                            GmailBadgeTone.Warning -> financeColors.warning.copy(alpha = 0.14f) to financeColors.warning
                            GmailBadgeTone.Positive -> financeColors.income.copy(alpha = 0.14f) to financeColors.income
                            GmailBadgeTone.Neutral -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        SettingsStatusPill(label = badge.label, containerColor = bg, contentColor = fg)
                    }
                },
                onClick = onGmail,
            )
            SettingsGroupDivider()
            SettingsGroupRow(
                title = stringResource(R.string.settings_sms_rescan_title),
                subtitle = smsRow.subtitle,
                leadingIcon = InboxTrayIcon,
                trailingBadge = smsRow.badge?.let { badge ->
                    {
                        val (bg, fg) = when (badge.tone) {
                            GmailBadgeTone.Warning -> financeColors.warning.copy(alpha = 0.14f) to financeColors.warning
                            GmailBadgeTone.Positive -> financeColors.income.copy(alpha = 0.14f) to financeColors.income
                            GmailBadgeTone.Neutral -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        SettingsStatusPill(label = badge.label, containerColor = bg, contentColor = fg)
                    }
                },
                enabled = smsRow.enabled && !busy,
                onClick = onRescanSms,
            )
            SettingsGroupDivider()
            SettingsGroupRow(
                title = stringResource(R.string.settings_sms_auto_scan_title),
                subtitle = autoScanSubtitle,
                trailingBadge = {
                    Switch(
                        checked = smsAutoScanEnabled && smsReadPermitted,
                        enabled = signedIn && !busy,
                        onCheckedChange = onToggleAutoScanSms,
                    )
                },
                showChevron = false,
                enabled = signedIn && !busy,
            )
        }
    }

    if (signedIn) {
        SettingsGroupCard(modifier = Modifier.padding(top = 4.dp)) {
            SettingsGroupRow(
                title = stringResource(R.string.settings_sign_out),
                leadingIcon = SignOutIcon,
                destructive = true,
                enabled = !busy,
                onClick = onSignOut,
            )
        }
        val (syncLabel, actionable) = syncStatusSummary(pendingSyncCount)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (actionable) Modifier.clickable(onClick = onOpenTransactions) else Modifier)
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!actionable) {
                Icon(
                    imageVector = CheckSmallIcon,
                    contentDescription = null,
                    tint = financeColors.income,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = syncLabel,
                style = MaterialTheme.typography.bodySmall,
                color = if (actionable) financeColors.warning else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Full-width pill segmented control for selecting System, Light, or Dark appearance. */
@Composable
internal fun AppearanceSegmentedControl(
    selected: Appearance,
    onSelect: (Appearance) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(50),
        color = colors.surfaceContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Appearance.entries.forEach { option ->
                val isSelected = selected == option
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(50))
                        .selectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = { onSelect(option) },
                        ),
                    shape = RoundedCornerShape(50),
                    color = if (isSelected) colors.surface else colors.surfaceContainer,
                    shadowElevation = if (isSelected) 1.dp else 0.dp,
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = if (isSelected) colors.onSurface else colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Preview(name = "Settings Soft Grouped Light", widthDp = 360, heightDp = 760)
@Preview(name = "Settings Soft Grouped Dark", widthDp = 360, heightDp = 760, uiMode = 0x20)
@Composable
private fun SettingsContentPreview() {
    FinanceTheme {
        FinanceScreen(R.string.settings, onBack = {}) {
            SettingsContent(
                signedIn = true,
                restoring = false,
                busy = false,
                error = null,
                appearance = Appearance.LIGHT,
                gmailStatus = "reauthorization_required",
                pendingSyncCount = 0,
                onAppearance = {},
                onAccounts = {},
                onGmail = {},
                onOpenTransactions = {},
                onSignOut = {},
            )
        }
    }
}
