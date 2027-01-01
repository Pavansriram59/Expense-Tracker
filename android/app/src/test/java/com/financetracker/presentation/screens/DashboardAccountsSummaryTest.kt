package com.financetracker.presentation.screens

import com.financetracker.domain.accounts.Account
import com.financetracker.domain.accounts.AccountType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardAccountsSummaryTest {
    private fun sampleAccount(
        id: String,
        name: String,
        type: AccountType,
        currency: String = "INR",
        currentMinor: Long,
        suffix: String? = null,
        archivedAt: String? = null,
    ) = Account(
        id = id,
        owner = "owner-1",
        name = name,
        type = type,
        currency = currency,
        openingMinor = currentMinor,
        currentMinor = currentMinor,
        suffix = suffix,
        createdAt = "2026-12-01T00:00:00Z",
        updatedAt = "2026-12-01T00:00:00Z",
        archivedAt = archivedAt,
    )

    @Test
    fun separatesLiquidAccountsFromCreditCardsAndExcludesArchived() {
        val accounts = listOf(
            sampleAccount("1", "HDFC Bank", AccountType.BANK, currentMinor = 1269300, suffix = "7752"),
            sampleAccount("2", "Cash Wallet", AccountType.CASH, currentMinor = 250000),
            sampleAccount("3", "Paytm Wallet", AccountType.UPI_WALLET, currentMinor = 100000),
            sampleAccount("4", "ICICI Card", AccountType.CREDIT_CARD, currentMinor = -210000, suffix = "9012"),
            sampleAccount("5", "Old Bank", AccountType.BANK, currentMinor = 999900, archivedAt = "2026-12-10T00:00:00Z"),
            sampleAccount("6", "Old Card", AccountType.CREDIT_CARD, currentMinor = -500000, archivedAt = "2026-12-11T00:00:00Z"),
        )

        val summary = summarizeDashboardAccounts(accounts)

        assertEquals(listOf("1", "2", "3"), summary.liquidAccounts.map { it.id })
        assertEquals(listOf("4"), summary.creditCards.map { it.id })
        assertEquals(listOf(CurrencyTotal("INR", 1619300)), summary.liquidTotalsByCurrency)
        assertEquals(listOf(CurrencyTotal("INR", 210000)), summary.creditDueTotalsByCurrency)
    }

    @Test
    fun keepsMultiCurrencyTotalsDistinct() {
        val accounts = listOf(
            sampleAccount("1", "HDFC INR", AccountType.BANK, currency = "INR", currentMinor = 50000),
            sampleAccount("2", "Wise USD", AccountType.BANK, currency = "USD", currentMinor = 12500),
            sampleAccount("3", "SBI INR", AccountType.BANK, currency = "INR", currentMinor = 25000),
            sampleAccount("4", "INR Card", AccountType.CREDIT_CARD, currency = "INR", currentMinor = -15000),
            sampleAccount("5", "USD Card", AccountType.CREDIT_CARD, currency = "USD", currentMinor = -3000),
        )

        val summary = summarizeDashboardAccounts(accounts)

        assertEquals(
            listOf(CurrencyTotal("INR", 75000), CurrencyTotal("USD", 12500)),
            summary.liquidTotalsByCurrency,
        )
        assertEquals(
            listOf(CurrencyTotal("INR", 15000), CurrencyTotal("USD", 3000)),
            summary.creditDueTotalsByCurrency,
        )
        assertEquals("₹750.00 · $125.00", formatCurrencyTotals(summary.liquidTotalsByCurrency))
        assertEquals("₹150.00 · $30.00", formatCurrencyTotals(summary.creditDueTotalsByCurrency))
    }

    @Test
    fun positiveCreditCardBalanceDoesNotCountAsAmountDueOrReduceOtherCardDebt() {
        val accounts = listOf(
            sampleAccount("1", "Card A", AccountType.CREDIT_CARD, currentMinor = -40000),
            sampleAccount("2", "Card B", AccountType.CREDIT_CARD, currentMinor = 15000),
        )

        val summary = summarizeDashboardAccounts(accounts)

        assertEquals(2, summary.creditCards.size)
        assertEquals(listOf(CurrencyTotal("INR", 40000)), summary.creditDueTotalsByCurrency)
    }

    @Test
    fun handlesZeroCreditCardsAndEmptyAccountList() {
        val empty = summarizeDashboardAccounts(emptyList())
        assertTrue(empty.liquidAccounts.isEmpty())
        assertTrue(empty.creditCards.isEmpty())
        assertTrue(empty.liquidTotalsByCurrency.isEmpty())
        assertTrue(empty.creditDueTotalsByCurrency.isEmpty())
        assertEquals("—", formatCurrencyTotals(empty.liquidTotalsByCurrency, emptyFallback = "—"))

        val onlySavings = summarizeDashboardAccounts(
            listOf(sampleAccount("1", "HDFC Bank", AccountType.BANK, currentMinor = 69300, suffix = "7752")),
        )
        assertEquals(1, onlySavings.liquidAccounts.size)
        assertTrue(onlySavings.creditCards.isEmpty())
        assertTrue(onlySavings.creditDueTotalsByCurrency.isEmpty())
        assertEquals("₹693.00", formatCurrencyTotals(onlySavings.liquidTotalsByCurrency))
    }

    @Test
    fun formatsMaskedAccountSubtitleWithOptionalSuffix() {
        val withSuffix = sampleAccount("1", "HDFC Bank", AccountType.BANK, currentMinor = 69300, suffix = "7752")
        val withoutSuffix = sampleAccount("2", "Cash", AccountType.CASH, currentMinor = 50000, suffix = null)
        val blankSuffix = sampleAccount("3", "Card", AccountType.CREDIT_CARD, currentMinor = 0, suffix = "   ")

        assertEquals("Bank · •••• 7752", formatMaskedAccountSubtitle(withSuffix))
        assertEquals("Cash", formatMaskedAccountSubtitle(withoutSuffix))
        assertEquals("Credit card", formatMaskedAccountSubtitle(blankSuffix))
    }
}
