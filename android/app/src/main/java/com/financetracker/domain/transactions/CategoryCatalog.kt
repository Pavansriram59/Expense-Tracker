package com.financetracker.domain.transactions

import com.financetracker.domain.accounts.formatMinorUnits
import java.util.Locale

internal enum class CategoryGroup {
    EXPENSE,
    INCOME,
}

internal data class TransactionCategory(
    val id: String,
    val name: String,
    val group: CategoryGroup,
)

/**
 * Shared built-in category catalog aligned with backend defaults while adding
 * common debit and credit categories for icon mapping and quick selection.
 */
internal object CategoryCatalog {
    val expenseCategories: List<TransactionCategory> = listOf(
        TransactionCategory("food", "Food & dining", CategoryGroup.EXPENSE),
        TransactionCategory("groceries", "Groceries", CategoryGroup.EXPENSE),
        TransactionCategory("shopping", "Shopping", CategoryGroup.EXPENSE),
        TransactionCategory("transport", "Transport", CategoryGroup.EXPENSE),
        TransactionCategory("travel", "Travel", CategoryGroup.EXPENSE),
        TransactionCategory("housing", "Housing", CategoryGroup.EXPENSE),
        TransactionCategory("bills", "Bills & utilities", CategoryGroup.EXPENSE),
        TransactionCategory("subscriptions", "Subscriptions", CategoryGroup.EXPENSE),
        TransactionCategory("health", "Health", CategoryGroup.EXPENSE),
        TransactionCategory("entertainment", "Entertainment", CategoryGroup.EXPENSE),
        TransactionCategory("education", "Education", CategoryGroup.EXPENSE),
        TransactionCategory("other", "Other", CategoryGroup.EXPENSE),
    )

    val incomeCategories: List<TransactionCategory> = listOf(
        TransactionCategory("salary", "Salary", CategoryGroup.INCOME),
        TransactionCategory("freelance", "Freelance", CategoryGroup.INCOME),
        TransactionCategory("refund", "Refund", CategoryGroup.INCOME),
        TransactionCategory("cashback", "Cashback & rewards", CategoryGroup.INCOME),
        TransactionCategory("interest", "Interest & dividends", CategoryGroup.INCOME),
        TransactionCategory("reimbursement", "Reimbursement", CategoryGroup.INCOME),
        TransactionCategory("other_income", "Other income", CategoryGroup.INCOME),
    )

    fun categoriesFor(kind: LedgerKind): List<TransactionCategory> = when (kind) {
        LedgerKind.EXPENSE -> expenseCategories
        LedgerKind.INCOME -> incomeCategories
        LedgerKind.TRANSFER -> emptyList()
    }

    /** Subset of popular categories shown as 1-tap chips in the transaction editor. */
    fun quickCategoriesFor(kind: LedgerKind): List<TransactionCategory> {
        val ids = when (kind) {
            LedgerKind.EXPENSE -> listOf("food", "groceries", "transport", "shopping", "bills", "health")
            LedgerKind.INCOME -> listOf("salary", "refund", "cashback", "freelance", "reimbursement")
            LedgerKind.TRANSFER -> emptyList()
        }
        val pool = categoriesFor(kind).associateBy { it.id }
        return ids.mapNotNull { pool[it] }
    }

    fun isBlankOrUncategorized(rawCategory: String?): Boolean {
        val trimmed = rawCategory?.trim().orEmpty()
        return trimmed.isEmpty() || trimmed.equals("uncategorized", ignoreCase = true)
    }

    fun isUncategorized(posting: Posting): Boolean =
        posting.kind != LedgerKind.TRANSFER && isBlankOrUncategorized(posting.category)

    /** Resolves a stored category label or common alias to a built-in catalog entry. */
    fun resolveCategory(kind: LedgerKind, rawCategory: String?): TransactionCategory? {
        if (kind == LedgerKind.TRANSFER || isBlankOrUncategorized(rawCategory)) return null
        val key = rawCategory!!.trim().lowercase(Locale.ROOT)
        val pool = categoriesFor(kind)
        pool.firstOrNull { it.name.equals(key, ignoreCase = true) || it.id == key }?.let { return it }

        val aliasId = when (kind) {
            LedgerKind.EXPENSE -> expenseAlias(key)
            LedgerKind.INCOME -> incomeAlias(key)
            LedgerKind.TRANSFER -> null
        } ?: return null
        return pool.firstOrNull { it.id == aliasId }
    }

    private fun expenseAlias(key: String): String? = when (key) {
        "food", "food & drinks", "food and drinks", "food and dining", "dining", "restaurant", "restaurants" -> "food"
        "grocery", "supermarket", "mart" -> "groceries"
        "shop", "retail", "clothes", "electronics" -> "shopping"
        "fuel", "petrol", "diesel", "cab", "taxi", "commute", "auto", "metro" -> "transport"
        "flight", "flights", "hotel", "hotels", "trip", "vacation" -> "travel"
        "rent", "home", "lease", "maintenance" -> "housing"
        "utility", "utilities", "bill", "bills", "electricity", "water", "gas", "internet", "broadband", "mobile", "recharge" -> "bills"
        "subscription", "streaming", "membership" -> "subscriptions"
        "healthcare", "medical", "pharmacy", "medicine", "hospital", "doctor", "fitness" -> "health"
        "movie", "movies", "cinema", "fun", "games", "gaming" -> "entertainment"
        "tuition", "school", "college", "course", "courses", "books" -> "education"
        "misc", "miscellaneous" -> "other"
        else -> null
    }

    private fun incomeAlias(key: String): String? = when (key) {
        "paycheck", "payroll", "wages", "stipend" -> "salary"
        "consulting", "contract", "invoice", "gig" -> "freelance"
        "refunds", "reversal", "chargeback", "return", "returned" -> "refund"
        "cashback", "reward", "rewards", "bonus", "referral" -> "cashback"
        "interest", "dividend", "dividends", "yield" -> "interest"
        "reimbursed", "split", "settlement", "settle", "transfer in" -> "reimbursement"
        "other", "misc", "credit", "deposit" -> "other_income"
        else -> null
    }
}

/**
 * Deterministic on-device keyword categorizer for imported debit and credit observations.
 * Leaves ambiguous payees uncategorized so the UI highlights them for manual selection.
 */
internal object TransactionCategorizer {
    private val expenseRules: List<Pair<String, Regex>> = listOf(
        "Food & dining" to wordRegex(
            "swiggy", "zomato", "starbucks", "mcdonald", "kfc", "domino", "pizza",
            "burger", "cafe", "coffee", "bakery", "restaurant", "dining", "biryani",
            "subway", "dunkin", "tea", "chai", "barbeque", "haldiram",
        ),
        "Groceries" to wordRegex(
            "blinkit", "zepto", "bigbasket", "instamart", "dmart", "d-mart", "jiomart",
            "grofers", "supermarket", "grocery", "groceries", "fresh", "organic",
            "more retail", "reliance smart", "spencer",
        ),
        "Shopping" to wordRegex(
            "amazon", "flipkart", "myntra", "ajio", "meesho", "nykaa", "croma",
            "reliance digital", "decathlon", "ikea", "zara", "h&m", "uniqlo",
            "westside", "lifestyle", "mall", "store",
        ),
        "Transport" to wordRegex(
            "uber", "ola", "rapido", "namma yatri", "metro", "irctc", "petrol",
            "diesel", "fuel", "hpcl", "bpcl", "iocl", "indian oil", "shell",
            "fastag", "parking", "toll", "bmtc", "redbus",
        ),
        "Travel" to wordRegex(
            "indigo", "air india", "vistara", "spicejet", "akasa", "makemytrip",
            "goibibo", "cleartrip", "airbnb", "booking.com", "oyo", "hotel",
            "resort", "flight", "airport", "agoda",
        ),
        "Bills & utilities" to wordRegex(
            "bescom", "electricity", "power", "water bill", "gas bill", "indane",
            "hp gas", "bharat gas", "broadband", "act fibernet", "airtel", "jio",
            "vodafone", "vi prepaid", "bsnl", "recharge", "utility", "utilities",
            "tata power", "adani electricity",
        ),
        "Subscriptions" to wordRegex(
            "netflix", "spotify", "amazon prime", "prime video", "hotstar", "disney",
            "youtube premium", "apple.com", "icloud", "google one", "chatgpt",
            "openai", "github", "microsoft 365", "adobe", "subscription",
        ),
        "Health" to wordRegex(
            "apollo", "pharmeasy", "1mg", "tata 1mg", "medplus", "netmeds",
            "hospital", "clinic", "pharmacy", "doctor", "diagnostic", "lab",
            "dental", "health", "cult.fit", "gym",
        ),
        "Entertainment" to wordRegex(
            "bookmyshow", "pvr", "inox", "cinepolis", "cinema", "movie",
            "ticket", "concert", "event", "steam", "playstation", "xbox",
        ),
        "Education" to wordRegex(
            "udemy", "coursera", "edx", "tuition", "university", "college",
            "school", "exam fee", "books", "library",
        ),
        "Housing" to wordRegex(
            "rent", "nobroker", "landlord", "maintenance", "society", "housing",
            "lease", "brokerage",
        ),
    )

    private val incomeRules: List<Pair<String, Regex>> = listOf(
        "Salary" to wordRegex(
            "salary", "payroll", "stipend", "paycheck", "sal cr", "monthly pay",
        ),
        "Refund" to wordRegex(
            "refund", "refunds", "reversal", "reversed", "chargeback", "returned", "return",
        ),
        "Cashback & rewards" to wordRegex(
            "cashback", "cash back", "reward", "rewards", "bonus", "referral", "perk",
        ),
        "Interest & dividends" to wordRegex(
            "interest", "int.pd", "int pd", "dividend", "dividends", "fd int", "savings int",
        ),
        "Freelance" to wordRegex(
            "freelance", "invoice", "consulting", "retainer", "client payment", "payout",
        ),
        "Reimbursement" to wordRegex(
            "reimbursement", "reimbursed", "splitwise", "split settle", "settle",
        ),
    )

    private fun wordRegex(vararg terms: String): Regex {
        val pattern = terms.joinToString("|") { term ->
            val escaped = Regex.escape(term)
            "(?<![a-z0-9])$escaped(?![a-z0-9])"
        }
        return Regex(pattern)
    }

    /** Suggests a built-in category label from payee/description and optional notes. */
    fun suggestCategory(kind: LedgerKind, description: String?, notes: String? = null): String? {
        if (kind == LedgerKind.TRANSFER) return null
        val haystack = listOfNotNull(description, notes)
            .joinToString(" ")
            .lowercase(Locale.ROOT)
            .trim()
        if (haystack.isEmpty()) return null
        val rules = if (kind == LedgerKind.INCOME) incomeRules else expenseRules
        return rules.firstOrNull { (_, pattern) -> pattern.containsMatchIn(haystack) }?.first
    }

    /** Prefills a draft category only when it is blank or explicitly uncategorized. */
    fun applyIfUncategorized(draft: PostingDraft): PostingDraft {
        if (draft.kind == LedgerKind.TRANSFER || !CategoryCatalog.isBlankOrUncategorized(draft.category)) {
            return draft
        }
        val suggested = suggestCategory(draft.kind, draft.description, draft.notes) ?: return draft
        return draft.copy(category = suggested)
    }

    /** Copies every canonical posting field into a draft while replacing only [category]. */
    fun draftWithCategory(posting: Posting, category: String): PostingDraft = PostingDraft(
        kind = posting.kind,
        accountId = posting.accountId,
        destinationId = posting.destinationId.orEmpty(),
        amount = formatMinorUnits(posting.amountMinor),
        currency = posting.currency,
        date = posting.date,
        category = category.trim(),
        description = posting.description.orEmpty(),
        notes = posting.notes.orEmpty(),
        method = posting.method.orEmpty(),
    )
}

/**
 * Filters expense postings for the Category Transactions drill-down screen.
 * Treats "Uncategorized" as matching NULL, blank, or explicit "Uncategorized" labels,
 * and always excludes voided and non-expense entries so totals match Insights.
 */
internal fun filterCategoryDrillDownPostings(
    postings: List<Posting>,
    category: String,
): List<Posting> {
    val targetUncategorized = CategoryCatalog.isBlankOrUncategorized(category)
    val targetKey = category.trim()
    return postings.filter { posting ->
        if (posting.voided || posting.kind != LedgerKind.EXPENSE) return@filter false
        if (targetUncategorized) {
            CategoryCatalog.isBlankOrUncategorized(posting.category)
        } else {
            posting.category?.trim().equals(targetKey, ignoreCase = true)
        }
    }
}
