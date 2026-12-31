package com.financetracker.domain.transactions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryCatalogTest {
    @Test
    fun autoCategorizesCommonDebitMerchantsAndPayees() {
        assertEquals("Food & dining", TransactionCategorizer.suggestCategory(LedgerKind.EXPENSE, "SWIGGY*ORDER"))
        assertEquals("Food & dining", TransactionCategorizer.suggestCategory(LedgerKind.EXPENSE, "Starbucks Coffee"))
        assertEquals("Groceries", TransactionCategorizer.suggestCategory(LedgerKind.EXPENSE, "Blinkit Instant"))
        assertEquals("Groceries", TransactionCategorizer.suggestCategory(LedgerKind.EXPENSE, "DMart Supermarket"))
        assertEquals("Shopping", TransactionCategorizer.suggestCategory(LedgerKind.EXPENSE, "AMAZON PAY INDIA"))
        assertEquals("Transport", TransactionCategorizer.suggestCategory(LedgerKind.EXPENSE, "UBER TRIP"))
        assertEquals("Travel", TransactionCategorizer.suggestCategory(LedgerKind.EXPENSE, "INDIGO AIRLINES"))
        assertEquals("Bills & utilities", TransactionCategorizer.suggestCategory(LedgerKind.EXPENSE, "BESCOM Electricity"))
        assertEquals("Subscriptions", TransactionCategorizer.suggestCategory(LedgerKind.EXPENSE, "Netflix.com"))
        assertEquals("Health", TransactionCategorizer.suggestCategory(LedgerKind.EXPENSE, "Apollo Pharmacy"))
        assertEquals("Entertainment", TransactionCategorizer.suggestCategory(LedgerKind.EXPENSE, "BookMyShow"))
        assertEquals("Education", TransactionCategorizer.suggestCategory(LedgerKind.EXPENSE, "Udemy Course"))
        assertEquals("Housing", TransactionCategorizer.suggestCategory(LedgerKind.EXPENSE, "Monthly Rent"))
    }

    @Test
    fun autoCategorizesCommonCreditAndIncomeEntries() {
        assertEquals("Salary", TransactionCategorizer.suggestCategory(LedgerKind.INCOME, "ACME CORP SALARY"))
        assertEquals("Refund", TransactionCategorizer.suggestCategory(LedgerKind.INCOME, "Amazon Refund"))
        assertEquals("Cashback & rewards", TransactionCategorizer.suggestCategory(LedgerKind.INCOME, "UPI Cashback Reward"))
        assertEquals("Interest & dividends", TransactionCategorizer.suggestCategory(LedgerKind.INCOME, "Savings INT.PD"))
        assertEquals("Freelance", TransactionCategorizer.suggestCategory(LedgerKind.INCOME, "Client Invoice Payout"))
        assertEquals("Reimbursement", TransactionCategorizer.suggestCategory(LedgerKind.INCOME, "Splitwise Reimbursement"))
    }

    @Test
    fun leavesAmbiguousPayeesAndTransfersUncategorized() {
        assertNull(TransactionCategorizer.suggestCategory(LedgerKind.EXPENSE, "HDFC Bank"))
        assertNull(TransactionCategorizer.suggestCategory(LedgerKind.EXPENSE, "AKSHINTALA PHANINDRA under UPI"))
        assertNull(TransactionCategorizer.suggestCategory(LedgerKind.INCOME, "HDFC Bank"))
        assertNull(TransactionCategorizer.suggestCategory(LedgerKind.TRANSFER, "Swiggy Rent Salary"))
    }

    @Test
    fun applyIfUncategorizedNeverOverridesExistingCategory() {
        val existing = PostingDraft(
            kind = LedgerKind.EXPENSE,
            accountId = "acc-1",
            amount = "120.00",
            category = "Other",
            description = "Swiggy",
        )
        assertEquals("Other", TransactionCategorizer.applyIfUncategorized(existing).category)

        val blank = existing.copy(category = "")
        assertEquals("Food & dining", TransactionCategorizer.applyIfUncategorized(blank).category)

        val uncategorized = existing.copy(category = "Uncategorized")
        assertEquals("Food & dining", TransactionCategorizer.applyIfUncategorized(uncategorized).category)
    }

    @Test
    fun resolvesCatalogAliasesAndFlagsUncategorizedCorrectly() {
        assertEquals("food", CategoryCatalog.resolveCategory(LedgerKind.EXPENSE, "Food & drinks")?.id)
        assertEquals("bills", CategoryCatalog.resolveCategory(LedgerKind.EXPENSE, "Utilities")?.id)
        assertEquals("refund", CategoryCatalog.resolveCategory(LedgerKind.INCOME, "Refunds")?.id)
        assertNull(CategoryCatalog.resolveCategory(LedgerKind.EXPENSE, "Uncategorized"))
        assertNull(CategoryCatalog.resolveCategory(LedgerKind.EXPENSE, ""))
        assertNotNull(CategoryCatalog.resolveCategory(LedgerKind.EXPENSE, "Food & dining"))

        val uncat = Posting(
            id = "p1", accountId = "acc", destinationId = null, kind = LedgerKind.EXPENSE,
            amountMinor = 27200, originalMinor = 27200, currency = "INR", date = "2026-12-25T06:25:00Z",
            category = null, description = "HDFC Bank", notes = null, method = null,
            version = 1, voided = false, sources = listOf("GMAIL"),
        )
        assertTrue(CategoryCatalog.isUncategorized(uncat))
        assertFalse(CategoryCatalog.isUncategorized(uncat.copy(category = "Other")))
        assertFalse(CategoryCatalog.isUncategorized(uncat.copy(kind = LedgerKind.TRANSFER)))
    }

    @Test
    fun draftWithCategoryPreservesEveryOtherPostingField() {
        val original = Posting(
            id = "p1", accountId = "bank-1", destinationId = null, kind = LedgerKind.EXPENSE,
            amountMinor = 27250, originalMinor = 27250, currency = "INR", date = "2026-12-25T06:25:00Z",
            category = null, description = "Zomato", notes = "Lunch", method = "UPI",
            version = 2, voided = false, sources = listOf("GMAIL"),
        )
        val updated = TransactionCategorizer.draftWithCategory(original, "  Food & dining  ")
        assertEquals(LedgerKind.EXPENSE, updated.kind)
        assertEquals("bank-1", updated.accountId)
        assertEquals("272.50", updated.amount)
        assertEquals("INR", updated.currency)
        assertEquals("2026-12-25T06:25:00Z", updated.date)
        assertEquals("Food & dining", updated.category)
        assertEquals("Zomato", updated.description)
        assertEquals("Lunch", updated.notes)
        assertEquals("UPI", updated.method)
    }

    @Test
    fun returnsFocusedQuickCategoriesByKind() {
        val expense = CategoryCatalog.quickCategoriesFor(LedgerKind.EXPENSE)
        assertEquals(listOf("food", "groceries", "transport", "shopping", "bills", "health"), expense.map { it.id })

        val income = CategoryCatalog.quickCategoriesFor(LedgerKind.INCOME)
        assertEquals(listOf("salary", "refund", "cashback", "freelance", "reimbursement"), income.map { it.id })

        assertTrue(CategoryCatalog.quickCategoriesFor(LedgerKind.TRANSFER).isEmpty())
    }

    @Test
    fun filtersCategoryDrillDownPostingsIncludingUncategorizedAndExcludesVoided() {
        val base = Posting(
            id = "p1", accountId = "bank", destinationId = null, kind = LedgerKind.EXPENSE,
            amountMinor = 27200, originalMinor = 27200, currency = "INR", date = "2026-12-25T06:25:00Z",
            category = "Food & dining", description = "HDFC Bank", notes = null, method = null,
            version = 1, voided = false, sources = listOf("GMAIL"),
        )
        val postings = listOf(
            base,
            base.copy(id = "p2", category = "food & dining"),
            base.copy(id = "p3", category = null),
            base.copy(id = "p4", category = "   "),
            base.copy(id = "p5", category = "Uncategorized"),
            base.copy(id = "p6", category = "Food & dining", voided = true),
            base.copy(id = "p7", category = "Food & dining", kind = LedgerKind.INCOME),
        )
        assertEquals(listOf("p1", "p2"), filterCategoryDrillDownPostings(postings, "Food & dining").map { it.id })
        assertEquals(listOf("p3", "p4", "p5"), filterCategoryDrillDownPostings(postings, "Uncategorized").map { it.id })
    }
}
