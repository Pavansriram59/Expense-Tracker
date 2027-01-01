package com.financetracker.presentation.screens

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.financetracker.domain.accounts.Account
import com.financetracker.domain.accounts.AccountType
import com.financetracker.domain.accounts.formatMinorUnits
import com.financetracker.presentation.components.formatCurrencyAmount

/** Per-currency aggregated balance in minor units (never mixes different currencies). */
internal data class CurrencyTotal(
    val currency: String,
    val amountMinor: Long,
)

/**
 * Dashboard account split separating active liquid accounts (bank, cash, digital wallet)
 * from active credit cards so debt is never mixed into liquid savings balance.
 */
internal data class DashboardAccountsSummary(
    val liquidAccounts: List<Account>,
    val creditCards: List<Account>,
    val liquidTotalsByCurrency: List<CurrencyTotal>,
    val creditDueTotalsByCurrency: List<CurrencyTotal>,
)

/**
 * Groups active accounts into liquid accounts and credit cards with currency-safe rollups.
 * Archived accounts are excluded from both decks and totals.
 * For credit cards, only negative `currentMinor` balances count as amount owed; positive
 * balances represent card credit and do not offset another card's debt.
 */
internal fun summarizeDashboardAccounts(accounts: List<Account>): DashboardAccountsSummary {
    val active = accounts.filter { it.archivedAt == null }
    val liquid = active.filter { it.type != AccountType.CREDIT_CARD }
    val credit = active.filter { it.type == AccountType.CREDIT_CARD }

    val liquidTotals = aggregateByCurrency(liquid) { it.currentMinor }
    val creditDueTotals = aggregateByCurrency(
        credit.filter { it.currentMinor < 0L },
    ) { -it.currentMinor }

    return DashboardAccountsSummary(
        liquidAccounts = liquid,
        creditCards = credit,
        liquidTotalsByCurrency = liquidTotals,
        creditDueTotalsByCurrency = creditDueTotals,
    )
}

private fun aggregateByCurrency(
    accounts: List<Account>,
    selector: (Account) -> Long,
): List<CurrencyTotal> {
    if (accounts.isEmpty()) return emptyList()
    val sums = LinkedHashMap<String, Long>()
    accounts.forEach { account ->
        val key = account.currency.trim().uppercase()
        sums[key] = (sums[key] ?: 0L) + selector(account)
    }
    return sums.map { (currency, minor) -> CurrencyTotal(currency, minor) }
}

/** Formats one or more per-currency totals as a concise display string separated by middle dots. */
internal fun formatCurrencyTotals(
    totals: List<CurrencyTotal>,
    emptyFallback: String = "",
): String {
    if (totals.isEmpty()) return emptyFallback
    return totals.joinToString(separator = " · ") { total ->
        formatCurrencyAmount(total.currency, formatMinorUnits(total.amountMinor))
    }
}

/** Formats an account subtitle like `"Bank · •••• 7752"` or `"Cash"` when no suffix is stored. */
internal fun formatMaskedAccountSubtitle(account: Account): String {
    val suffix = account.suffix?.trim()?.takeIf { it.isNotEmpty() }
    return if (suffix != null) "${account.type.label} · •••• $suffix" else account.type.label
}

private val TotalSavingsBrush = Brush.linearGradient(listOf(Color(0xFF0F172A), Color(0xFF1E293B)))

private val SavingsDeckBrushes = listOf(
    Brush.linearGradient(listOf(Color(0xFF1E3A8A), Color(0xFF3B5BDB))),
    Brush.linearGradient(listOf(Color(0xFF0F766E), Color(0xFF14B8A6))),
    Brush.linearGradient(listOf(Color(0xFF334155), Color(0xFF475569))),
    Brush.linearGradient(listOf(Color(0xFF3730A3), Color(0xFF6366F1))),
)

private val CreditDeckBrushes = listOf(
    Brush.linearGradient(listOf(Color(0xFF1F2937), Color(0xFF374151))),
    Brush.linearGradient(listOf(Color(0xFF7C2D12), Color(0xFFB45309))),
    Brush.linearGradient(listOf(Color(0xFF4C1D95), Color(0xFF7C3AED))),
    Brush.linearGradient(listOf(Color(0xFF3F3F46), Color(0xFF52525B))),
)

/** Returns the card background brush for the total savings summary slide. */
internal fun totalSavingsCardBrush(): Brush = TotalSavingsBrush

/** Returns a deterministic gradient brush for an individual liquid account card slide. */
internal fun savingsAccountCardBrush(index: Int): Brush =
    SavingsDeckBrushes[index.mod(SavingsDeckBrushes.size)]

/** Returns a deterministic gradient brush for an individual credit card slide. */
internal fun creditCardBrush(index: Int): Brush =
    CreditDeckBrushes[index.mod(CreditDeckBrushes.size)]

/** Returns the gradient brush corresponding to an [AccountType] for live card previews. */
internal fun accountTypeBrush(type: AccountType): Brush = when (type) {
    AccountType.BANK -> SavingsDeckBrushes[0]
    AccountType.CASH -> SavingsDeckBrushes[1]
    AccountType.CREDIT_CARD -> CreditDeckBrushes[1]
    AccountType.UPI_WALLET -> SavingsDeckBrushes[3]
}

/** Returns a concise chip label for an [AccountType]. */
internal fun accountTypeShortLabel(type: AccountType): String = when (type) {
    AccountType.BANK -> "Bank"
    AccountType.CASH -> "Cash"
    AccountType.CREDIT_CARD -> "Card"
    AccountType.UPI_WALLET -> "Wallet"
}
