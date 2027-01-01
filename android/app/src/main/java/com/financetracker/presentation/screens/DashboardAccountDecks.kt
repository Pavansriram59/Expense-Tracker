package com.financetracker.presentation.screens

import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.financetracker.R
import com.financetracker.domain.accounts.Account
import com.financetracker.domain.accounts.formatMinorUnits
import com.financetracker.presentation.components.formatCurrencyAmount
import com.financetracker.presentation.theme.financeColors
import kotlinx.coroutines.launch

private val DeckCardShape = RoundedCornerShape(18.dp)
private val DeckPeekPadding = PaddingValues(end = 28.dp)
private val DeckPageSpacing = 10.dp

/**
 * Swipeable carousel for liquid accounts only (bank, cash, digital wallet).
 * Slide 0 displays the combined savings balance explicitly excluding credit cards;
 * subsequent slides show individual account cards.
 */
@Composable
internal fun SavingsAccountsDeck(
    summary: DashboardAccountsSummary,
    fallbackBalance: String? = null,
    onSelectAccount: (Account) -> Unit,
    onViewAllAccounts: () -> Unit,
    onAddAccount: () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DeckSectionHeader(
            title = stringResource(R.string.savings_accounts_title),
            actionLabel = stringResource(R.string.view_all_short),
            showAddIcon = false,
            onAction = onViewAllAccounts,
        )
        if (summary.liquidAccounts.isEmpty()) {
            EmptyDeckCard(
                title = stringResource(R.string.savings_accounts_empty_title),
                subtitle = stringResource(R.string.savings_accounts_empty_hint),
                actionLabel = stringResource(R.string.add_transaction_short),
                onAction = onAddAccount,
            )
            return@Column
        }
        val slideCount = summary.liquidAccounts.size + 1
        val pagerState = rememberPagerState(pageCount = { slideCount })
        val scope = rememberCoroutineScope()
        val totalDisplay = formatCurrencyTotals(
            summary.liquidTotalsByCurrency,
            emptyFallback = fallbackBalance ?: stringResource(R.string.balance_unavailable),
        )
        val countSubtitle = pluralStringResource(
            R.plurals.savings_account_count_excl_credit,
            summary.liquidAccounts.size,
            summary.liquidAccounts.size,
        )

        HorizontalPager(
            state = pagerState,
            contentPadding = DeckPeekPadding,
            pageSpacing = DeckPageSpacing,
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            if (page == 0) {
                GradientBalanceCard(
                    brush = totalSavingsCardBrush(),
                    label = stringResource(R.string.total_savings_balance),
                    amount = totalDisplay,
                    badge = stringResource(R.string.savings_accounts_all_badge),
                    footerLeft = countSubtitle,
                    footerRight = stringResource(R.string.savings_account_active),
                    isHeroAmount = true,
                    onClick = null,
                )
            } else {
                val account = summary.liquidAccounts[page - 1]
                GradientBalanceCard(
                    brush = savingsAccountCardBrush(page - 1),
                    label = account.name,
                    amount = formatCurrencyAmount(account.currency, formatMinorUnits(account.displayMinor)),
                    badge = account.type.label,
                    footerLeft = formatMaskedAccountSubtitle(account),
                    footerRight = stringResource(R.string.savings_account_active),
                    isHeroAmount = false,
                    onClick = { onSelectAccount(account) },
                )
            }
        }
        CarouselFooterRow(
            pageCount = slideCount,
            currentPage = pagerState.currentPage,
            hint = stringResource(R.string.carousel_swipe_hint),
            onSelectPage = { target -> scope.launch { pagerState.animateScrollToPage(target) } },
        )
    }
}

/**
 * Separate swipeable carousel for credit cards placed at the end of the Dashboard screen.
 * Displays only fields present in the current [Account] model (name, masked last 4 digits,
 * balance label, and amount owed or card credit) without fabricating limits or due dates.
 */
@Composable
internal fun CreditCardsDeck(
    summary: DashboardAccountsSummary,
    onSelectCard: (Account) -> Unit,
    onAddCard: () -> Unit,
) {
    val cards = summary.creditCards
    val dueDisplay = if (summary.creditDueTotalsByCurrency.isEmpty()) {
        stringResource(R.string.credit_cards_no_dues)
    } else {
        stringResource(
            R.string.credit_cards_due_prefix,
            formatCurrencyTotals(summary.creditDueTotalsByCurrency),
        )
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CreditCardsHeader(cards.size, dueDisplay)
        if (cards.isEmpty()) {
            EmptyDeckCard(
                title = stringResource(R.string.credit_cards_empty_title),
                subtitle = stringResource(R.string.credit_cards_empty_hint),
                actionLabel = stringResource(R.string.credit_cards_add_action),
                onAction = onAddCard,
            )
        } else {
            val pagerState = rememberPagerState(pageCount = { cards.size })
            val scope = rememberCoroutineScope()
            HorizontalPager(
                state = pagerState,
                contentPadding = if (cards.size > 1) DeckPeekPadding else PaddingValues(0.dp),
                pageSpacing = DeckPageSpacing,
                modifier = Modifier.fillMaxWidth(),
            ) { page ->
                val card = cards[page]
                val cardTitle = card.suffix?.trim()?.takeIf { it.isNotEmpty() }
                    ?.let { "${card.name} · •••• $it" } ?: card.name
                GradientBalanceCard(
                    brush = creditCardBrush(page),
                    label = cardTitle,
                    amount = formatCurrencyAmount(card.currency, formatMinorUnits(card.displayMinor)),
                    badge = card.balanceLabel,
                    footerLeft = card.type.label,
                    footerRight = stringResource(R.string.savings_account_active),
                    isHeroAmount = false,
                    onClick = { onSelectCard(card) },
                )
            }
            CarouselFooterRow(
                pageCount = cards.size,
                currentPage = pagerState.currentPage,
                trailingActionLabel = "+ ${stringResource(R.string.credit_cards_add_action)}",
                onTrailingAction = onAddCard,
                onSelectPage = { target -> scope.launch { pagerState.animateScrollToPage(target) } },
            )
        }
    }
}

@Composable
private fun DeckSectionHeader(
    title: String,
    actionLabel: String,
    showAddIcon: Boolean = true,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() },
        )
        TextButton(
            onClick = onAction,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            modifier = Modifier.heightIn(min = 36.dp),
        ) {
            if (showAddIcon) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(2.dp))
            }
            Text(actionLabel, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun CreditCardsHeader(cardCount: Int, dueDisplay: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = stringResource(R.string.credit_cards_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            Surface(
                shape = CircleShape,
                color = financeColors.warning.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, financeColors.warning.copy(alpha = 0.28f)),
            ) {
                Text(
                    text = pluralStringResource(R.plurals.credit_card_count_short, cardCount, cardCount),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = financeColors.warning,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        Text(
            text = dueDisplay,
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GradientBalanceCard(
    brush: Brush,
    label: String,
    amount: String,
    badge: String,
    footerLeft: String,
    footerRight: String,
    isHeroAmount: Boolean,
    onClick: (() -> Unit)?,
) {
    val clickModifier = if (onClick != null) {
        Modifier.clickable(role = Role.Button, onClick = onClick)
    } else {
        Modifier
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DeckCardShape)
            .background(brush)
            .then(clickModifier)
            .padding(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = amount,
                        style = (if (isHeroAmount) {
                            MaterialTheme.typography.headlineMedium
                        } else {
                            MaterialTheme.typography.headlineSmall
                        }).copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.Bold,
                        ),
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.16f),
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.16f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = footerLeft,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = footerRight,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.82f),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun EmptyDeckCard(
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DeckCardShape)
            .clickable(role = Role.Button, onClick = onAction),
        shape = DeckCardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = onAction) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun CarouselFooterRow(
    pageCount: Int,
    currentPage: Int,
    hint: String? = null,
    trailingActionLabel: String? = null,
    onTrailingAction: (() -> Unit)? = null,
    onSelectPage: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (pageCount > 1) {
            CarouselDots(pageCount, currentPage, onSelectPage)
        } else {
            Spacer(Modifier.width(1.dp))
        }
        when {
            trailingActionLabel != null && onTrailingAction != null -> {
                TextButton(
                    onClick = onTrailingAction,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.heightIn(min = 32.dp),
                ) {
                    Text(trailingActionLabel, style = MaterialTheme.typography.labelLarge)
                }
            }
            hint != null && pageCount > 1 -> {
                Text(
                    text = hint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CarouselDots(
    count: Int,
    currentPage: Int,
    onSelectPage: (Int) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.animateContentSize(),
    ) {
        repeat(count) { index ->
            val selected = index == currentPage
            val cd = stringResource(R.string.carousel_page_cd, index + 1, count)
            Box(
                modifier = Modifier
                    .height(6.dp)
                    .width(if (selected) 18.dp else 6.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.outlineVariant,
                    )
                    .clickable(role = Role.Tab) { onSelectPage(index) }
                    .semantics { contentDescription = cd },
            )
        }
    }
}
