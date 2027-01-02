package com.financetracker.presentation.transactions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financetracker.R
import com.financetracker.domain.transactions.Candidate
import com.financetracker.domain.transactions.IstZone
import com.financetracker.domain.transactions.LedgerKind
import com.financetracker.domain.transactions.PostingDraft
import com.financetracker.presentation.components.CheckSmallIcon
import com.financetracker.presentation.components.CloseSmallIcon
import com.financetracker.presentation.components.MessageImportIcon
import com.financetracker.presentation.components.SettingsGroupCard
import com.financetracker.presentation.components.SettingsGroupDivider
import com.financetracker.presentation.components.SettingsStatusPill
import com.financetracker.presentation.components.currencySymbol
import com.financetracker.presentation.screens.FinanceScreen
import com.financetracker.presentation.theme.FinanceSpacing
import com.financetracker.presentation.theme.FinanceTheme
import com.financetracker.presentation.theme.financeColors
import com.financetracker.presentation.theme.tabularNumbers
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val GroupDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH)
private val TimeOnlyFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

/** A date-bucketed group of imported candidates displayed in one soft grouped card. */
internal data class PendingDateGroup(
    val label: String,
    val items: List<Candidate>,
)

/**
 * Formats an amount string with currency symbol and digit grouping while keeping exact decimals.
 * Uses Indian lakh/crore grouping for `INR` (e.g. `"50000.00"` → `"₹50,000.00"`) and standard
 * 3-digit grouping for other currencies (e.g. `"1250.50"` → `"$1,250.50"`).
 */
internal fun formatGroupedCurrencyAmount(currency: String, amount: String): String {
    val trimmed = amount.trim()
    val sign = when {
        trimmed.startsWith("-") -> "-"
        trimmed.startsWith("+") -> "+"
        else -> ""
    }
    val unsigned = if (sign.isNotEmpty()) trimmed.drop(1) else trimmed
    val dotIndex = unsigned.indexOf('.')
    val rawInt = (if (dotIndex >= 0) unsigned.substring(0, dotIndex) else unsigned).replace(",", "")
    val fraction = if (dotIndex >= 0) unsigned.substring(dotIndex) else ""
    val normalizedCurrency = currency.trim().uppercase(Locale.ROOT)
    val groupedInt = if (rawInt.all(Char::isDigit) && rawInt.isNotEmpty()) {
        if (normalizedCurrency == "INR") groupIndianDigits(rawInt) else groupStandardDigits(rawInt)
    } else {
        rawInt
    }
    val symbol = currencySymbol(normalizedCurrency)
    val separator = if (symbol.length > 1 && symbol.all(Char::isLetter)) " " else ""
    return "$sign$symbol$separator$groupedInt$fraction"
}

private fun groupIndianDigits(digits: String): String {
    if (digits.length <= 3) return digits
    val lastThree = digits.takeLast(3)
    val prefix = digits.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
    return "$prefix,$lastThree"
}

private fun groupStandardDigits(digits: String): String {
    if (digits.length <= 3) return digits
    return digits.reversed().chunked(3).joinToString(",").reversed()
}

/** Groups candidates by IST calendar date (newest first), placing unparseable dates under "UNDATED". */
internal fun groupCandidatesByIstDate(candidates: List<Candidate>): List<PendingDateGroup> {
    if (candidates.isEmpty()) return emptyList()
    val parsed = candidates.map { candidate ->
        val localDate = if (candidate.draft.date.isBlank()) null else {
            runCatching { Instant.parse(candidate.draft.date).atZone(IstZone).toLocalDate() }.getOrNull()
        }
        localDate to candidate
    }
    val dated = parsed.filter { it.first != null }
        .groupBy { it.first as LocalDate }
        .entries
        .sortedByDescending { it.key }
        .map { (date, entries) ->
            PendingDateGroup(
                label = date.format(GroupDateFormatter).uppercase(Locale.ENGLISH),
                items = entries.map { it.second },
            )
        }
    val undated = parsed.filter { it.first == null }.map { it.second }
    return if (undated.isNotEmpty()) dated + PendingDateGroup(label = "UNDATED", items = undated) else dated
}

/** Extracts a concise IST clock label (e.g. "11:55 AM") from an ISO-8601 timestamp. */
internal fun formatCandidateTime(isoDate: String): String =
    if (isoDate.isBlank()) "" else {
        runCatching { Instant.parse(isoDate).atZone(IstZone).format(TimeOnlyFormatter) }.getOrDefault("")
    }

/** Formats raw source identifiers such as `GMAIL` or `SMS` into concise display labels. */
internal fun formatCandidateSources(sources: List<String>): String =
    sources
        .distinct()
        .joinToString(", ") { raw ->
            when (raw.trim().uppercase(Locale.ROOT)) {
                "GMAIL" -> "Gmail"
                "SMS" -> "SMS"
                "MANUAL" -> "Manual"
                else -> raw.lowercase(Locale.ROOT).replaceFirstChar(Char::uppercaseChar)
            }
        }

/** Compact top-bar pill button for triggering SMS import directly from Pending Transactions. */
@Composable
internal fun ImportSmsHeaderPill(enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, if (enabled) colors.primary.copy(alpha = 0.7f) else colors.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.primary),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        modifier = Modifier.heightIn(min = 36.dp),
    ) {
        Icon(
            imageVector = MessageImportIcon,
            contentDescription = null,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = stringResource(R.string.pending_import_sms),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Full-width pill segmented control for Pending, Approved (CONFIRMED), and Rejected review states. */
internal val PendingReviewStatusTabs: List<String> = listOf("PENDING", "REJECTED")

/** Normalizes any legacy candidate tab status (e.g. `CONFIRMED`) to the two supported review tabs. */
internal fun normalizePendingReviewStatus(status: String): String = when (status) {
    "REJECTED", "DUPLICATE" -> "REJECTED"
    else -> "PENDING"
}

@Composable
internal fun PendingStatusSegmentedControl(
    selectedStatus: String,
    pendingCount: Int?,
    hasMorePending: Boolean,
    enabled: Boolean,
    onSelect: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val normalized = normalizePendingReviewStatus(selectedStatus)
    val tabs = PendingReviewStatusTabs.map { key ->
        key to stringResource(
            if (key == "PENDING") R.string.pending_tab_pending else R.string.pending_tab_rejected,
        )
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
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
            tabs.forEach { (key, label) ->
                val isSelected = normalized == key
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(50))
                        .selectable(
                            selected = isSelected,
                            enabled = enabled,
                            role = Role.RadioButton,
                            onClick = { onSelect(key) },
                        ),
                    shape = RoundedCornerShape(50),
                    color = if (isSelected) colors.surface else colors.surfaceContainer,
                    shadowElevation = if (isSelected) 1.dp else 0.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = if (isSelected) colors.onSurface else colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (key == "PENDING" && pendingCount != null && pendingCount > 0) {
                            Spacer(Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.primaryContainer)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (hasMorePending) "$pendingCount+" else "$pendingCount",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp,
                                    ).tabularNumbers(),
                                    color = colors.primary,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Hybrid Soft Grouped List + inline quick-triage view for imported transaction candidates. */
@Composable
internal fun PendingReviewContent(
    selectedStatus: String,
    candidates: List<Candidate>,
    hasMore: Boolean,
    busy: Boolean,
    onSelectStatus: (String) -> Unit,
    onOpenCandidate: (Candidate) -> Unit,
    onApprove: (Candidate) -> Unit,
    onReject: (Candidate) -> Unit,
) {
    val normalizedStatus = normalizePendingReviewStatus(selectedStatus)
    val isPendingTab = normalizedStatus == "PENDING"
    PendingStatusSegmentedControl(
        selectedStatus = normalizedStatus,
        pendingCount = if (isPendingTab) candidates.size else null,
        hasMorePending = hasMore,
        enabled = !busy,
        onSelect = onSelectStatus,
    )

    val groups = groupCandidatesByIstDate(candidates)
    groups.forEach { group ->
        Column(verticalArrangement = Arrangement.spacedBy(FinanceSpacing.small)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (group.label == "UNDATED") stringResource(R.string.pending_undated) else group.label,
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.8.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = pluralStringResource(R.plurals.pending_item_count, group.items.size, group.items.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SettingsGroupCard {
                group.items.forEachIndexed { index, candidate ->
                    PendingCandidateRow(
                        candidate = candidate,
                        busy = busy,
                        onOpen = { onOpenCandidate(candidate) },
                        onApprove = { onApprove(candidate) },
                        onReject = { onReject(candidate) },
                    )
                    if (index < group.items.lastIndex) SettingsGroupDivider()
                }
            }
        }
    }

    if (isPendingTab && candidates.isNotEmpty()) {
        Text(
            text = stringResource(R.string.pending_footer_hint),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    } else if (selectedStatus == "REJECTED" || selectedStatus == "DUPLICATE") {
        val showingDuplicates = selectedStatus == "DUPLICATE"
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextButton(
                onClick = { onSelectStatus(if (showingDuplicates) "REJECTED" else "DUPLICATE") },
                enabled = !busy,
            ) {
                Text(
                    text = stringResource(
                        if (showingDuplicates) R.string.pending_back_to_rejected
                        else R.string.pending_view_duplicates,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun PendingCandidateRow(
    candidate: Candidate,
    busy: Boolean,
    onOpen: () -> Unit,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val title = candidate.draft.description.ifBlank { "Imported transaction" }
    val amountText = formatGroupedCurrencyAmount(candidate.originalCurrency, candidate.originalAmount)
    val metadata = listOfNotNull(
        formatCandidateTime(candidate.draft.date).takeIf(String::isNotBlank),
        formatCandidateSources(candidate.sources).takeIf(String::isNotBlank),
    ).joinToString(" · ")
    val rejectCd = stringResource(R.string.pending_reject_cd)
    val approveCd = stringResource(R.string.pending_approve_cd)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !busy, onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = amountText,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold).tabularNumbers(),
                color = colors.onSurface,
                maxLines = 1,
                softWrap = false,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = metadata,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (candidate.status == "PENDING") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TriageCircleButton(
                        icon = CloseSmallIcon,
                        containerColor = colors.error.copy(alpha = 0.12f),
                        iconTint = colors.error,
                        contentDesc = rejectCd,
                        enabled = !busy,
                        onClick = onReject,
                    )
                    TriageCircleButton(
                        icon = CheckSmallIcon,
                        containerColor = financeColors.income.copy(alpha = 0.14f),
                        iconTint = financeColors.income,
                        contentDesc = approveCd,
                        enabled = !busy,
                        onClick = onApprove,
                    )
                }
            } else {
                val (label, bg, fg) = when (candidate.status) {
                    "CONFIRMED" -> Triple("Approved", financeColors.income.copy(alpha = 0.14f), financeColors.income)
                    "REJECTED" -> Triple("Rejected", colors.errorContainer, colors.onErrorContainer)
                    "DUPLICATE" -> Triple("Duplicate", colors.surfaceContainerHigh, colors.onSurfaceVariant)
                    else -> Triple(
                        candidate.status.lowercase(Locale.ROOT).replaceFirstChar(Char::uppercaseChar),
                        colors.surfaceContainerHigh,
                        colors.onSurfaceVariant,
                    )
                }
                SettingsStatusPill(label = label, containerColor = bg, contentColor = fg)
            }
        }
    }
}

@Composable
private fun TriageCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    containerColor: androidx.compose.ui.graphics.Color,
    iconTint: androidx.compose.ui.graphics.Color,
    contentDesc: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val alpha = if (enabled) 1f else 0.45f
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = contentDesc },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(containerColor.copy(alpha = containerColor.alpha * alpha)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint.copy(alpha = alpha),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

private val PreviewCandidates = listOf(
    Candidate(
        id = "p1",
        version = 1,
        source = "GMAIL",
        status = "PENDING",
        draft = PostingDraft(LedgerKind.EXPENSE, "acc", amount = "50000.00", currency = "INR", date = "2026-12-25T06:25:00Z", description = "HDFC Bank"),
        sources = listOf("GMAIL"),
    ),
    Candidate(
        id = "p2",
        version = 1,
        source = "GMAIL",
        status = "PENDING",
        draft = PostingDraft(LedgerKind.EXPENSE, "acc", amount = "1593.00", currency = "INR", date = "2026-12-25T06:25:00Z", description = "HDFC Bank"),
        sources = listOf("GMAIL"),
    ),
    Candidate(
        id = "p3",
        version = 1,
        source = "GMAIL",
        status = "PENDING",
        draft = PostingDraft(LedgerKind.EXPENSE, "acc", amount = "60000.00", currency = "INR", date = "2026-12-25T06:25:00Z", description = "HDFC Bank"),
        sources = listOf("GMAIL"),
    ),
    Candidate(
        id = "p4",
        version = 1,
        source = "GMAIL",
        status = "PENDING",
        draft = PostingDraft(LedgerKind.EXPENSE, "acc", amount = "14454.00", currency = "INR", date = "2026-12-25T06:25:00Z", description = "HDFC Bank"),
        sources = listOf("GMAIL"),
    ),
)

@Preview(name = "Pending Queue Light", widthDp = 360, heightDp = 760)
@Preview(name = "Pending Queue Dark", widthDp = 360, heightDp = 760, uiMode = 0x20)
@Composable
private fun PendingReviewPreview() {
    FinanceTheme {
        FinanceScreen(
            title = R.string.pending_title_short,
            onBack = {},
            trailingAction = { ImportSmsHeaderPill(enabled = true, onClick = {}) },
        ) {
            PendingReviewContent(
                selectedStatus = "PENDING",
                candidates = PreviewCandidates,
                hasMore = false,
                busy = false,
                onSelectStatus = {},
                onOpenCandidate = {},
                onApprove = {},
                onReject = {},
            )
        }
    }
}
