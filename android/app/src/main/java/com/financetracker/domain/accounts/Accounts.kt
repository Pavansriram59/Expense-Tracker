package com.financetracker.domain.accounts

import java.math.BigDecimal
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

internal enum class AccountType(val label: String) {
    BANK("Bank"), CASH("Cash"), CREDIT_CARD("Credit card"), UPI_WALLET("Digital wallet"),
}

internal data class Account(
    val id: String,
    val owner: String,
    val name: String,
    val type: AccountType,
    val currency: String,
    val openingMinor: Long,
    val currentMinor: Long,
    val suffix: String?,
    val createdAt: String,
    val updatedAt: String,
    val archivedAt: String?,
) {
    val balanceLabel: String
        get() = when {
            type != AccountType.CREDIT_CARD -> "Balance"
            currentMinor > 0 -> "Card credit"
            else -> "Amount owed"
        }

    val displayMinor: Long
        get() = if (type == AccountType.CREDIT_CARD && currentMinor < 0) -currentMinor else currentMinor
}

internal data class AccountDraft(
    val name: String = "",
    val type: AccountType = AccountType.BANK,
    val currency: String = "INR",
    val opening: String = "0.00",
    val suffix: String = "",
) {
    fun validate(creating: Boolean): String? {
        if (name.trim().length !in 1..100) return "Enter a name with 1–100 characters."
        if (suffix.isNotEmpty() && !suffix.matches(Regex("[0-9]{4}"))) {
            return "Enter only the last four digits, or leave the reference blank."
        }
        if (!creating) return null
        if (!currency.matches(Regex("[a-zA-Z]{3}"))) return "Enter a three-letter currency code."
        return validateOpening(type, opening)
    }
}

internal fun validateOpening(type: AccountType, opening: String): String? {
    if (!opening.matches(Regex("-?[0-9]{1,12}(\\.[0-9]{1,2})?"))) {
        return "Enter up to 12 whole digits and at most two decimal places."
    }
    val direction = opening.toBigDecimal().signum()
    if (type == AccountType.CREDIT_CARD && direction > 0) return "Enter debt as a negative amount."
    if (type != AccountType.CREDIT_CARD && direction < 0) return "Enter a nonnegative opening balance."
    return null
}

internal fun toMinorUnits(value: String): Long = value.toBigDecimal().movePointRight(2).longValueExact()

internal fun formatMinorUnits(value: Long): String = BigDecimal.valueOf(value, 2).toPlainString()

internal class AccountSession(val owner: String, val accessToken: String)

internal class SessionExpired : Exception()

/** Shared authenticated identity for foreground reads and owner-scoped background work. */
internal interface AccountSessions {
    val active: StateFlow<AccountSession?>
    suspend fun restore()
    suspend fun establish(session: AccountSession)
    suspend fun clear(expected: AccountSession): Boolean
}

internal interface AccountRepository {
    /** Create a profile without establishing a local session. */
    suspend fun register(name: String, email: String, password: String)
    suspend fun signIn(email: String, password: String): AccountSession
    suspend fun signOut(session: AccountSession)
    fun accounts(owner: String): Flow<List<Account>>
    suspend fun refresh(session: AccountSession)
    suspend fun detail(session: AccountSession, id: String): Account
    suspend fun create(session: AccountSession, draft: AccountDraft)
    suspend fun update(session: AccountSession, id: String, draft: AccountDraft)
    suspend fun archive(session: AccountSession, id: String)
}
