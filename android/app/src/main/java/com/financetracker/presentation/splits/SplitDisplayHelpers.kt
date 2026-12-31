package com.financetracker.presentation.splits

import com.financetracker.domain.splits.Friend
import java.math.BigDecimal
import java.util.Locale

/** Returns up to two uppercase initials for circular friend avatars. */
internal fun friendInitials(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (parts.isEmpty()) return "?"
    val letters = if (parts.size == 1) parts[0].take(1) else "${parts[0].first()}${parts[1].first()}"
    return letters.uppercase(Locale.ROOT)
}

/** Formats a count with singular or plural unit label. */
internal fun pluralize(count: Int, singular: String, plural: String = "${singular}s"): String =
    "$count ${if (count == 1) singular else plural}"

/**
 * Sums positive friend receivables per ISO currency using exact [BigDecimal] arithmetic.
 * Currencies are never converted or combined into one value.
 */
internal fun owedByCurrency(friends: List<Friend>): Map<String, String> {
    val totals = sortedMapOf<String, BigDecimal>()
    friends.forEach { friend ->
        friend.balances.forEach { (currency, raw) ->
            val value = raw.trim().toBigDecimalOrNull() ?: return@forEach
            if (value > BigDecimal.ZERO) {
                val code = currency.trim().uppercase(Locale.ROOT)
                totals[code] = (totals[code] ?: BigDecimal.ZERO) + value
            }
        }
    }
    return totals.mapValues { (_, amount) -> amount.setScale(2).toPlainString() }
}

/** Reports whether a friend currently owes a positive balance in any currency. */
internal fun hasPositiveBalance(friend: Friend): Boolean =
    friend.balances.values.any { (it.trim().toBigDecimalOrNull() ?: BigDecimal.ZERO) > BigDecimal.ZERO }

/** Picks the primary currency owed by a friend for compact avatar subtext. */
internal fun primaryFriendBalance(friend: Friend): Pair<String, String>? =
    friend.balances
        .mapNotNull { (code, raw) ->
            val value = raw.trim().toBigDecimalOrNull() ?: return@mapNotNull null
            if (value > BigDecimal.ZERO) code.trim().uppercase(Locale.ROOT) to value else null
        }
        .sortedBy { it.first }
        .firstOrNull()
        ?.let { (code, value) -> code to value.setScale(2).toPlainString() }

/** Shows the rail's "All" button only when archived friends exist or active count reaches [threshold]. */
internal fun shouldShowAllFriendsButton(friends: List<Friend>, threshold: Int = 5): Boolean =
    friends.any { it.archived } || friends.count { !it.archived } >= threshold
