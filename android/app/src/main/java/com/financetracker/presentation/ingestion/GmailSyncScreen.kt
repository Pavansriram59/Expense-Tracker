package com.financetracker.presentation.ingestion

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.R
import com.financetracker.data.ingestion.GmailBatch
import com.financetracker.data.ingestion.GmailStatus
import com.financetracker.domain.transactions.IstZone
import com.financetracker.presentation.components.CalendarOutlineIcon
import com.financetracker.presentation.components.ChevronDownIcon
import com.financetracker.presentation.components.FinanceLoadingState
import com.financetracker.presentation.components.FinanceMessage
import com.financetracker.presentation.components.MailOutlineIcon
import com.financetracker.presentation.components.SettingsGroupCard
import com.financetracker.presentation.components.SettingsGroupDivider
import com.financetracker.presentation.components.SettingsGroupRow
import com.financetracker.presentation.components.SettingsSectionHeader
import com.financetracker.presentation.components.SettingsStatusPill
import com.financetracker.presentation.components.UnlinkIcon
import com.financetracker.presentation.screens.FinanceScreen
import com.financetracker.presentation.theme.FinanceSpacing
import com.financetracker.presentation.theme.FinanceTheme
import com.financetracker.presentation.theme.financeColors
import com.financetracker.presentation.transactions.LedgerConfirmation
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val MonthDayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
private val MonthDayYearFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH)

/** Formats an ISO date range (YYYY-MM-DD) into a compact label such as "Dec 1 – Dec 25, 2026". */
internal fun formatImportRange(from: String, to: String): String = runCatching {
    val start = LocalDate.parse(from)
    val end = LocalDate.parse(to)
    if (start.year == end.year) {
        "${start.format(MonthDayFormatter)} – ${end.format(MonthDayYearFormatter)}"
    } else {
        "${start.format(MonthDayYearFormatter)} – ${end.format(MonthDayYearFormatter)}"
    }
}.getOrElse { "$from to $to" }

/** Returns a concise human-readable heading for a [GmailBatch]. */
internal fun formatBatchTitle(batch: GmailBatch): String = when (batch.stage) {
    "bootstrap" -> "Initial mailbox scan"
    "recovery" -> "Recovery scan"
    "history" -> "New messages"
    else -> formatImportRange(batch.from, batch.to)
}

/** Formats concise batch counters while omitting zero secondary counts for faster scanning. */
internal fun formatBatchStats(batch: GmailBatch): String = buildList {
    add("${batch.staged} new")
    if (batch.duplicates > 0) add("${batch.duplicates} dup")
    if (batch.skipped > 0) add("${batch.skipped} skipped")
    if (batch.failed > 0 || (batch.staged == 0 && batch.duplicates == 0 && batch.skipped == 0)) {
        add("${batch.failed} failed")
    }
}.joinToString(" · ")

/** Renders the streamlined Soft Grouped List Gmail connection destination with pull-to-refresh. */
@Composable
internal fun GmailSyncRoute(
    model: GmailSyncViewModel,
    onAccounts: () -> Unit,
    onBack: () -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var browserUnavailable by remember { mutableStateOf(false) }
    LaunchedEffect(state.signedIn) { if (state.signedIn) model.refresh() }
    LaunchedEffect(state.browser) {
        state.browser?.let { address ->
            browserUnavailable = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address))) }.isFailure
            model.consumedBrowser()
        }
    }
    GmailSyncContent(
        state = state,
        browserUnavailable = browserUnavailable,
        onRefresh = model::refresh,
        onConnect = model::openConsent,
        onDisconnect = model::disconnect,
        onSyncNew = { model.start("incremental") },
        onImportRange = model::startHistoricalRange,
        onRetry = model::retry,
        onResume = model::resume,
        onAccounts = onAccounts,
        onBack = onBack,
    )
}

/** Stateless Soft Grouped List Gmail connection screen shared by the route and previews. */
@Composable
internal fun GmailSyncContent(
    state: GmailSyncState,
    browserUnavailable: Boolean,
    onRefresh: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onSyncNew: () -> Unit,
    onImportRange: (LocalDate, LocalDate) -> Unit,
    onRetry: () -> Unit,
    onResume: (GmailBatch) -> Unit,
    onAccounts: () -> Unit,
    onBack: () -> Unit,
) {
    var confirmDisconnect by remember { mutableStateOf(false) }
    val status = state.status?.status
    val canSync = !state.busy && status == "connected"
    val batches = (listOfNotNull(state.progress) + state.recent).distinctBy { it.id }

    FinanceScreen(
        title = R.string.gmail_connection,
        onBack = onBack,
        refreshing = state.busy && state.progress == null,
        onRefresh = if (state.signedIn) onRefresh else null,
    ) {
        if (browserUnavailable) FinanceMessage("No browser could open Google authorization.", error = true)
        state.message?.let { FinanceMessage(it) }
        if (state.busy && state.progress != null) FinanceLoadingState("Working…")

        if (state.signedIn) {
            GmailStatusCard(
                status = status,
                lastSuccess = state.status?.lastSuccess,
                busy = state.busy,
                onConnect = onConnect,
            )

            ImportTransactionsCard(
                status = status,
                canSync = canSync,
                hasRetry = state.retry != null,
                onSyncNew = onSyncNew,
                onImportRange = onImportRange,
                onRetry = onRetry,
            )

            if (batches.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(FinanceSpacing.small)) {
                    SettingsSectionHeader(stringResource(R.string.gmail_section_recent))
                    SettingsGroupCard {
                        batches.forEachIndexed { index, batch ->
                            GmailBatchRow(batch = batch, canSync = canSync, onResume = { onResume(batch) })
                            if (index < batches.lastIndex) SettingsGroupDivider()
                        }
                    }
                }
            }

            if (status != null && status != "disconnected") {
                SettingsGroupCard {
                    SettingsGroupRow(
                        title = if (status == "revocation_pending") "Retry revocation" else "Disconnect Gmail",
                        leadingIcon = UnlinkIcon,
                        destructive = true,
                        showChevron = false,
                        enabled = !state.busy,
                        onClick = { confirmDisconnect = true },
                    )
                }
            }
        } else {
            SettingsGroupCard {
                SettingsGroupRow(
                    title = "Sign in to manage Gmail",
                    subtitle = stringResource(R.string.settings_sign_in_hint),
                    leadingIcon = MailOutlineIcon,
                    onClick = onAccounts,
                )
            }
        }
    }

    if (confirmDisconnect) {
        LedgerConfirmation(
            "Disconnect Gmail?",
            "Mailbox access stops. Existing transactions stay in your ledger.",
            { confirmDisconnect = false },
            {
                confirmDisconnect = false
                onDisconnect()
            },
        )
    }
}

@Composable
private fun GmailStatusCard(
    status: String?,
    lastSuccess: String?,
    busy: Boolean,
    onConnect: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val (badgeLabel, badgeBg, badgeFg) = when (status) {
        "connected" -> Triple("Connected", financeColors.income.copy(alpha = 0.14f), financeColors.income)
        "disconnected" -> Triple("Not connected", colors.surfaceContainerHigh, colors.onSurfaceVariant)
        "reauthorization_required" -> Triple("Reconnect required", financeColors.warning.copy(alpha = 0.16f), financeColors.warning)
        "revocation_pending" -> Triple("Revocation pending", colors.surfaceContainerHigh, colors.onSurfaceVariant)
        else -> Triple("Unavailable", colors.surfaceContainerHigh, colors.onSurfaceVariant)
    }
    val formattedLastSync = remember(lastSuccess) { formatLastSync(lastSuccess) }

    SettingsGroupCard {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(colors.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MailOutlineIcon,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.gmail_title_short),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.gmail_last_sync, formattedLastSync),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                SettingsStatusPill(label = badgeLabel, containerColor = badgeBg, contentColor = badgeFg)
            }
            if (status == "disconnected" || status == "reauthorization_required") {
                Button(
                    onClick = onConnect,
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(
                        text = if (status == "disconnected") "Connect Gmail" else "Reconnect Gmail",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportTransactionsCard(
    status: String?,
    canSync: Boolean,
    hasRetry: Boolean,
    onSyncNew: () -> Unit,
    onImportRange: (LocalDate, LocalDate) -> Unit,
    onRetry: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val today = remember { LocalDate.now(IstZone) }
    var expanded by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var dateFrom by remember { mutableStateOf<LocalDate?>(today.minusDays(6)) }
    var dateTo by remember { mutableStateOf<LocalDate?>(today) }

    val validation = remember(dateFrom, dateTo, today) { validateImportRange(dateFrom, dateTo, today) }
    val chevronRotation by animateFloatAsState(if (expanded) 180f else 0f, label = "range-chevron")
    val rangeSubtitle = when (validation) {
        is ImportRangeValidation.Valid -> {
            val label = formatImportRange(validation.from.toString(), validation.toInclusive.toString())
            val unit = if (validation.days == 1L) "day" else "days"
            "$label · ${validation.days} $unit"
        }
        is ImportRangeValidation.Invalid -> "Invalid range"
        ImportRangeValidation.Incomplete -> stringResource(R.string.gmail_pick_date_range)
    }

    Column(verticalArrangement = Arrangement.spacedBy(FinanceSpacing.small)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SettingsSectionHeader(stringResource(R.string.gmail_section_import))
            Text(
                text = stringResource(R.string.gmail_pull_to_refresh_hint),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        SettingsGroupCard {
            Column(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val helperText = when {
                        !canSync && status == "reauthorization_required" -> stringResource(R.string.gmail_reconnect_to_sync)
                        !canSync && status == "disconnected" -> stringResource(R.string.gmail_connect_to_sync)
                        else -> null
                    }
                    helperText?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Button(
                        onClick = onSyncNew,
                        enabled = canSync && !hasRetry,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Box(Modifier.size(8.dp))
                        Text(
                            text = stringResource(R.string.gmail_sync_new),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        )
                    }
                    Text(
                        text = stringResource(R.string.gmail_sync_new_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                    if (hasRetry) {
                        TextButton(
                            onClick = onRetry,
                            enabled = canSync,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        ) {
                            Text("Retry import")
                        }
                    }
                }

                SettingsGroupDivider()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expanded = !expanded }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surfaceContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = CalendarOutlineIcon,
                            contentDescription = null,
                            tint = colors.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.gmail_import_date_range),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                            color = colors.onSurface,
                        )
                        Text(
                            text = rangeSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = ChevronDownIcon,
                        contentDescription = if (expanded) "Collapse date range" else "Expand date range",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp).rotate(chevronRotation),
                    )
                }

                AnimatedVisibility(visible = expanded) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            ImportRangePreset.entries.forEach { preset ->
                                val (presetFrom, presetTo) = preset.resolve(today)
                                val selected = dateFrom == presetFrom && dateTo == presetTo
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        dateFrom = presetFrom
                                        dateTo = presetTo
                                    },
                                    label = { Text(preset.label, style = MaterialTheme.typography.labelMedium) },
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            DateFieldBox(
                                label = stringResource(R.string.gmail_date_from_label),
                                date = dateFrom,
                                modifier = Modifier.weight(1f),
                                onClick = { showDatePicker = true },
                            )
                            DateFieldBox(
                                label = stringResource(R.string.gmail_date_to_label),
                                date = dateTo,
                                modifier = Modifier.weight(1f),
                                onClick = { showDatePicker = true },
                            )
                        }

                        val isError = validation is ImportRangeValidation.Invalid
                        val helperBannerText = when (validation) {
                            is ImportRangeValidation.Valid -> {
                                val unit = if (validation.days == 1L) "day" else "days"
                                "${validation.days} $unit selected (max $MaxHistoricalImportDays days per import)."
                            }
                            is ImportRangeValidation.Invalid -> validation.message
                            ImportRangeValidation.Incomplete -> "Select both a start date and an end date."
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isError) colors.errorContainer.copy(alpha = 0.65f) else colors.surfaceContainer,
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = helperBannerText,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isError) colors.onErrorContainer else colors.onSurfaceVariant,
                            )
                        }

                        val validRange = validation as? ImportRangeValidation.Valid
                        val ctaLabel = when {
                            validRange != null ->
                                "Import ${formatImportRange(validRange.from.toString(), validRange.toInclusive.toString())}"
                            isError -> "Choose a valid date range"
                            else -> "Select a date range"
                        }
                        OutlinedButton(
                            onClick = {
                                if (validRange != null) onImportRange(validRange.from, validRange.toInclusive)
                            },
                            enabled = canSync && !hasRetry && validRange != null,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (canSync && !hasRetry && validRange != null) colors.primary else colors.outlineVariant,
                            ),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = ctaLabel,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        GmailDateRangeSheet(
            initialFrom = dateFrom,
            initialTo = dateTo,
            today = today,
            onDismiss = { showDatePicker = false },
            onApply = { from, to ->
                dateFrom = from
                dateTo = to
                showDatePicker = false
            },
        )
    }
}

@Composable
private fun DateFieldBox(
    label: String,
    date: LocalDate?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, colors.outlineVariant, RoundedCornerShape(10.dp))
                .background(colors.surfaceContainer)
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                text = date?.format(MonthDayYearFormatter) ?: "Select",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = if (date != null) colors.onSurface else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun GmailBatchRow(batch: GmailBatch, canSync: Boolean, onResume: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val (badgeLabel, badgeBg, badgeFg) = when (batch.status) {
        "completed_with_errors" -> Triple(
            stringResource(R.string.gmail_badge_errors),
            financeColors.warning.copy(alpha = 0.16f),
            financeColors.warning,
        )
        "completed" -> Triple("Done", financeColors.income.copy(alpha = 0.14f), financeColors.income)
        "failed" -> Triple("Failed", colors.errorContainer, colors.onErrorContainer)
        "running" -> Triple("Running", colors.primaryContainer, colors.onPrimaryContainer)
        "reauthorization_required" -> Triple(
            stringResource(R.string.gmail_badge_reconnect),
            financeColors.warning.copy(alpha = 0.16f),
            financeColors.warning,
        )
        else -> Triple(
            batch.status.replace('_', ' ').replaceFirstChar(Char::uppercaseChar),
            colors.surfaceContainerHigh,
            colors.onSurfaceVariant,
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = formatBatchTitle(batch),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            SettingsStatusPill(label = badgeLabel, containerColor = badgeBg, contentColor = badgeFg)
        }
        Text(
            text = formatBatchStats(batch),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
        Text(
            text = "${batch.pages} pages read",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant.copy(alpha = 0.72f),
        )
        if (batch.coverageGap) {
            Text(
                text = "Gmail history expired. The recovery scan covers only seven days.",
                style = MaterialTheme.typography.bodySmall,
                color = financeColors.warning,
            )
        }
        batch.errorCode?.let {
            Text(
                text = gmailError(it),
                style = MaterialTheme.typography.bodySmall,
                color = colors.error,
            )
        }
        batch.retryAt?.let {
            Text(
                text = "Retry after ${formatLastSync(it)}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        if (batch.status in setOf("running", "retry_wait", "reauthorization_required", "failed")) {
            TextButton(
                onClick = onResume,
                enabled = canSync,
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
            ) {
                Text(if (batch.status == "failed") "Restart import" else "Resume import")
            }
        }
    }
}

private val PreviewGmailState = GmailSyncState(
    signedIn = true,
    status = GmailStatus("connected", lastSuccess = "2027-01-02T05:31:07.677690Z"),
    recent = listOf(
        GmailBatch(
            id = "b1",
            status = "completed_with_errors",
            mode = "historical",
            stage = "historical",
            from = "2026-12-01",
            to = "2026-12-25",
            pages = 12,
            staged = 27,
            duplicates = 15,
            skipped = 1,
            failed = 13,
        ),
        GmailBatch(
            id = "b2",
            status = "completed_with_errors",
            mode = "historical",
            stage = "historical",
            from = "2026-12-18",
            to = "2026-12-25",
            pages = 4,
            staged = 15,
            duplicates = 0,
            skipped = 0,
            failed = 4,
        ),
    ),
)

@Preview(name = "Gmail Connection Light", widthDp = 360, heightDp = 760)
@Preview(name = "Gmail Connection Dark", widthDp = 360, heightDp = 760, uiMode = 0x20)
@Composable
private fun GmailSyncPreview() {
    FinanceTheme {
        GmailSyncContent(
            state = PreviewGmailState,
            browserUnavailable = false,
            onRefresh = {},
            onConnect = {},
            onDisconnect = {},
            onSyncNew = {},
            onImportRange = { _, _ -> },
            onRetry = {},
            onResume = {},
            onAccounts = {},
            onBack = {},
        )
    }
}
