package com.financetracker.presentation.components

import java.util.Locale

/** Maps ISO-4217 currency codes to UI display symbols without altering wire or domain codes. */
internal fun currencySymbol(currency: String): String = when (currency.trim().uppercase(Locale.ROOT)) {
    "INR" -> "₹"
    "USD" -> "$"
    "EUR" -> "€"
    "GBP" -> "£"
    "JPY" -> "¥"
    else -> currency.trim().uppercase(Locale.ROOT)
}

/**
 * Formats an amount for UI display with its currency symbol, keeping any sign before the symbol
 * (for example: `"-₹272.00"`, `"+₹850.00"`, `"$12.50"`, or `"AUD 12.50"`).
 */
internal fun formatCurrencyAmount(currency: String, amount: String, signedPrefix: String = ""): String {
    val trimmed = amount.trim()
    val hasNegative = trimmed.startsWith("-")
    val hasPositive = trimmed.startsWith("+")
    val unsigned = if (hasNegative || hasPositive) trimmed.drop(1) else trimmed
    val sign = when {
        hasNegative -> "-"
        signedPrefix.isNotEmpty() -> signedPrefix
        hasPositive -> "+"
        else -> ""
    }
    val symbol = currencySymbol(currency)
    val separator = if (symbol.length > 1 && symbol.all(Char::isLetter)) " " else ""
    return "$sign$symbol$separator$unsigned"
}
