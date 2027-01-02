package com.financetracker.presentation.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.Icons
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.financetracker.R
import com.financetracker.domain.accounts.Account
import com.financetracker.domain.accounts.formatMinorUnits
import com.financetracker.domain.transactions.LedgerKind
import com.financetracker.domain.transactions.Posting
import com.financetracker.presentation.components.BankAccountIcon
import com.financetracker.presentation.components.FinanceBadge
import com.financetracker.presentation.components.FinanceButton
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceEmptyState
import com.financetracker.presentation.components.FinanceErrorState
import com.financetracker.presentation.components.FinanceGlyph
import com.financetracker.presentation.components.FinanceLoadingState
import com.financetracker.presentation.components.FinancePage
import com.financetracker.presentation.components.FinanceTextField
import com.financetracker.presentation.components.ImportReviewIcon
import com.financetracker.presentation.components.RecurringRepeatIcon
import com.financetracker.presentation.components.formatCurrencyAmount
import com.financetracker.presentation.theme.FinanceSpacing
import com.financetracker.presentation.theme.FinanceTheme
import com.financetracker.presentation.theme.financeColors
import com.financetracker.presentation.transactions.CompactTransactionRow
import com.financetracker.domain.transactions.IstZone
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CompactDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)

/** Splits a formatted balance like "INR -272.00" into major ("INR -272") and minor (".00"). */
internal fun splitDisplayAmount(display: String): Pair<String, String> {
    val dot = display.lastIndexOf('.')
    if (dot <= 0 || dot >= display.lastIndex) return display to ""
    val minor = display.substring(dot)
    return if (minor.length in 2..4 && minor.drop(1).all(Char::isDigit)) {
        display.substring(0, dot) to minor
    } else {
        display to ""
    }
}

/** Formats an ISO-8601 timestamp into a concise date label like "Dec 29" in IST. */
internal fun formatCompactDate(isoDate: String): String =
    runCatching {
        Instant.parse(isoDate).atZone(IstZone).format(CompactDateFormatter)
    }.getOrDefault(isoDate.take(10))

@Composable
internal fun DashboardScreen(
    onPending: () -> Unit,
    previewBalance: String? = null,
    onSplits: (() -> Unit)? = null,
    onProfile: () -> Unit = {},
    onSearch: () -> Unit = {},
    liveBalance: String? = null,
    balanceHeaderAction: @Composable () -> Unit = {},
    heroBody: @Composable () -> Unit = {},
    savingsDeck: (@Composable () -> Unit)? = null,
    cashflowCard: (@Composable () -> Unit)? = null,
    quickActions: @Composable () -> Unit = {},
    recentTransactions: @Composable () -> Unit = {},
    activityInsights: (@Composable () -> Unit)? = null,
    creditCardsDeck: (@Composable () -> Unit)? = null,
    reviewPreview: @Composable () -> Unit = {},
    overview: @Composable () -> Unit = {},
    details: @Composable () -> Unit = {},
) {
    FinanceScreen(
        title = R.string.dashboard,
        centerTitle = false,
        trailingAction = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                IconButton(onClick = onSearch) {
                    Surface(
                        modifier = Modifier.size(36.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = stringResource(R.string.search_imports),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                ProfileHeaderButton(onClick = onProfile)
            }
        },
    ) {
        overview()
        if (savingsDeck != null) {
            savingsDeck()
        } else {
            FinanceCard {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(FinanceSpacing.small),
                ) {
                    Text(
                        stringResource(R.string.balance),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                    balanceHeaderAction()
                }
                val shownBalance = liveBalance ?: previewBalance ?: stringResource(R.string.balance_unavailable)
                val (major, minor) = splitDisplayAmount(shownBalance)
                val balanceText = buildAnnotatedString {
                    append(major)
                    if (minor.isNotEmpty()) {
                        withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) {
                            append(minor)
                        }
                    }
                }
                Text(
                    balanceText,
                    style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (liveBalance == null) {
                    Text(
                        stringResource(if (previewBalance == null) R.string.balance_description else R.string.preview_only),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                heroBody()
            }
        }
        if (cashflowCard != null) cashflowCard()
        quickActions()
        recentTransactions()
        if (activityInsights != null) {
            activityInsights()
        } else {
            ActivityAndInsightsCard(
                onPending = onPending,
                onRecurring = {},
                reviewBadge = reviewPreview,
            )
        }
        if (creditCardsDeck != null) creditCardsDeck()
        details()
    }
}

/** Displays up to 4 recent postings with an upper-right "+ Add" button and bottom-right arrow. */
@Composable
internal fun RecentTransactionsCard(
    postings: List<Posting>,
    onViewAll: () -> Unit,
    onSelectPosting: (Posting) -> Unit,
    onSelectCategory: ((Posting) -> Unit)? = null,
    onAdd: () -> Unit = {},
) {
    FinanceCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.recent_transactions),
                Modifier.semantics { heading() }.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            FilledTonalButton(
                onClick = onAdd,
                shape = MaterialTheme.shapes.small,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.add_transaction_short))
            }
        }
        if (postings.isEmpty()) {
            Text(
                stringResource(R.string.recent_transactions_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val preview = postings.take(4)
            Column(Modifier.fillMaxWidth()) {
                preview.forEachIndexed { index, posting ->
                    val canChangeCategory = onSelectCategory != null && !posting.voided && posting.kind != LedgerKind.TRANSFER
                    CompactTransactionRow(
                        posting = posting,
                        onCategoryClick = if (canChangeCategory) ({ onSelectCategory?.invoke(posting) }) else null,
                        onClick = { onSelectPosting(posting) },
                    )
                    if (index < preview.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onViewAll) {
                Text(stringResource(R.string.view_all_short))
            }
            IconButton(onClick = onViewAll) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.view_all_transactions),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Grouped card consolidating Import review and Recurring payments under "Pending & upcoming". */
@Composable
internal fun ActivityAndInsightsCard(
    onPending: () -> Unit,
    onRecurring: () -> Unit,
    reviewBadge: @Composable () -> Unit = {},
) {
    FinanceCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.pending_and_upcoming),
                Modifier.semantics { heading() }.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(R.string.action_needed),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(Modifier.fillMaxWidth()) {
            InsightMenuRow(
                icon = ImportReviewIcon,
                iconTint = financeColors.warning,
                iconContainer = financeColors.warning.copy(alpha = 0.14f),
                title = stringResource(R.string.import_review),
                subtitle = stringResource(R.string.import_review_subtitle),
                trailingBadge = reviewBadge,
                onClick = onPending,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
            InsightMenuRow(
                icon = RecurringRepeatIcon,
                iconTint = financeColors.settlement,
                iconContainer = financeColors.settlement.copy(alpha = 0.14f),
                title = stringResource(R.string.recurring_title),
                subtitle = stringResource(R.string.recurring_subtitle),
                onClick = onRecurring,
            )
        }
    }
}

@Composable
private fun InsightMenuRow(
    icon: ImageVector,
    iconTint: Color,
    iconContainer: Color,
    title: String,
    subtitle: String,
    trailingBadge: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier.size(40.dp),
            shape = RoundedCornerShape(10.dp),
            color = iconContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailingBadge != null) trailingBadge()
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Displays up to 4 accounts matching the Recent transactions card layout. */
@Composable
internal fun AccountsSummaryCard(
    accounts: List<Account>,
    onViewAll: () -> Unit,
    onSelectAccount: (Account) -> Unit,
    onAdd: () -> Unit = {},
) {
    FinanceCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.accounts),
                Modifier.semantics { heading() }.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            FilledTonalButton(
                onClick = onAdd,
                shape = MaterialTheme.shapes.small,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.add_transaction_short))
            }
        }
        val activeAccounts = accounts.filter { it.archivedAt == null }
        if (activeAccounts.isEmpty()) {
            Text(
                stringResource(R.string.accounts_card_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val preview = activeAccounts.take(4)
            Column(Modifier.fillMaxWidth()) {
                preview.forEachIndexed { index, account ->
                    AccountSummaryRow(account) { onSelectAccount(account) }
                    if (index < preview.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onViewAll) {
                Text(stringResource(R.string.view_all_accounts))
            }
            IconButton(onClick = onViewAll) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.view_all_accounts),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AccountSummaryRow(account: Account, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FinanceGlyph {
            Icon(BankAccountIcon, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                account.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                account.type.label + (account.suffix?.let { " · •••• $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            formatCurrencyAmount(account.currency, formatMinorUnits(account.displayMinor)),
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
internal fun PlaceholderScreen(
    @StringRes title: Int,
    @StringRes stateTitle: Int,
    @StringRes description: Int,
    @StringRes action: Int? = null,
    onAction: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
) {
    FinanceScreen(title, onBack) {
        FinanceEmptyState(stringResource(stateTitle), stringResource(description))
        if (action != null && onAction != null) FinanceButton(stringResource(action), onAction)
    }
}

@Composable
internal fun SettingsScreen(
    @StringRes title: Int,
    @StringRes action: Int,
    @StringRes description: Int,
    onAction: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    FinanceScreen(title, onBack) {
        SettingsLink(stringResource(action), stringResource(description), onAction)
    }
}

/** Returns true when a top-level tab should display the sticky top-right profile button. */
internal fun shouldShowTopBarProfile(hasBack: Boolean, inDetailOrEditor: Boolean = false): Boolean =
    !hasBack && !inDetailOrEditor

/** Shared sticky top-right profile avatar button displayed across all primary bottom-nav tabs. */
@Composable
internal fun ProfileHeaderButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.Person,
                contentDescription = stringResource(R.string.open_profile),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
internal fun FinanceScreen(
    @StringRes title: Int,
    onBack: (() -> Unit)? = null,
    leadingAction: (@Composable () -> Unit)? = null,
    trailingAction: (@Composable () -> Unit)? = null,
    floatingAction: (@Composable () -> Unit)? = null,
    centerTitle: Boolean = onBack == null && leadingAction != null,
    refreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    FinancePage(
        title = stringResource(title),
        onBack = onBack,
        leadingAction = leadingAction,
        trailingAction = trailingAction,
        floatingAction = floatingAction,
        centerTitle = centerTitle,
        refreshing = refreshing,
        onRefresh = onRefresh,
    ) { content() }
}

@Composable
internal fun SettingsLink(title: String, detail: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(detail) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

private val PreviewRecentPostings = listOf(
    Posting(
        id = "prev-1",
        accountId = "acc-1",
        destinationId = null,
        kind = LedgerKind.INCOME,
        amountMinor = 85000,
        originalMinor = 85000,
        currency = "INR",
        date = "2026-12-28T09:00:00Z",
        category = "Salary",
        description = "Bank Transfer",
        notes = null,
        method = "IMPS",
        version = 1,
        voided = false,
        sources = listOf("SMS"),
    ),
    Posting(
        id = "prev-2",
        accountId = "acc-1",
        destinationId = null,
        kind = LedgerKind.EXPENSE,
        amountMinor = 27200,
        originalMinor = 27200,
        currency = "INR",
        date = "2026-12-27T18:30:00Z",
        category = "Dining",
        description = "Corner Coffee",
        notes = null,
        method = "UPI",
        version = 1,
        voided = false,
        sources = listOf("MANUAL"),
    ),
)

@Preview(name = "Dashboard light", widthDp = 360, heightDp = 760)
@Preview(name = "Dashboard dark", widthDp = 360, heightDp = 760, uiMode = 0x20)
@Composable
private fun DashboardPreview() {
    FinanceTheme {
        DashboardScreen(
            onPending = {},
            onSplits = {},
            previewBalance = "₹12,480.43",
            balanceHeaderAction = { FinanceBadge("2026-12") },
            recentTransactions = {
                RecentTransactionsCard(PreviewRecentPostings, onViewAll = {}, onSelectPosting = {}, onAdd = {})
            },
            reviewPreview = { FinanceBadge("25+", financeColors.warning) },
        )
    }
}

@Preview(name = "Large text on a compact screen", widthDp = 320, heightDp = 680, fontScale = 1.5f)
@Composable
private fun DashboardLargeTextPreview() {
    FinanceTheme {
        DashboardScreen(
            onPending = {},
            onSplits = {},
            previewBalance = "₹12,480.43",
            balanceHeaderAction = { FinanceBadge("2026-12") },
            recentTransactions = {
                RecentTransactionsCard(PreviewRecentPostings, onViewAll = {}, onSelectPosting = {}, onAdd = {})
            },
            reviewPreview = { FinanceBadge("25+", financeColors.warning) },
        )
    }
}

@Preview(name = "Pending light", widthDp = 360, heightDp = 640)
@Composable
private fun PendingPreview() {
    FinanceTheme {
        PlaceholderScreen(R.string.pending_transactions, R.string.pending_empty, R.string.pending_description)
    }
}

@Preview(name = "Component states", widthDp = 380, heightDp = 700)
@Composable
private fun ComponentsPreview() {
    FinanceTheme {
        FinanceScreen(R.string.pending_transactions) {
            FinanceTextField("Example merchant", {}, "Search imports")
            FinanceLoadingState("Loading imports")
            FinanceErrorState("Could not load imports", "Try again.", "Retry", {})
        }
    }
}
