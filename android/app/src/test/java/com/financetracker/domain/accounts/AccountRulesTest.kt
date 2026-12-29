package com.financetracker.domain.accounts

import com.financetracker.data.accounts.AccountDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AccountRulesTest {
    @Test
    fun exactOpeningAndCurrentBalances() {
        val account = position(owner = "owner", kind = "CASH", balance = "0.29").forOwner("owner")
        assertEquals(29L, account.openingMinor)
        assertEquals(account.openingMinor, account.currentMinor)
        assertEquals("0.29", formatMinorUnits(account.displayMinor))
    }

    @Test
    fun openingValidationSeparatesCardDebtFromAssetBalances() {
        assertNull(validateOpening(AccountType.CREDIT_CARD, "-120.05"))
        assertNotNull(validateOpening(AccountType.CREDIT_CARD, "120.05"))
        assertNotNull(validateOpening(AccountType.BANK, "-1"))
        assertNotNull(validateOpening(AccountType.CASH, "0.001"))
        assertNotNull(validateOpening(AccountType.UPI_WALLET, "1000000000000"))
        val card = position("owner", "CREDIT_CARD", "-120.05").forOwner("owner")
        assertEquals(-12005L, card.currentMinor)
        assertEquals(12005L, card.displayMinor)
        assertEquals("Amount owed", card.balanceLabel)
    }

    @Test
    fun validatesCreateAndEditDraftsIncludingOpeningPosition() {
        val draft = AccountDraft(name = "Wallet", opening = "0.001")
        assertNotNull(draft.validate(creating = true))
        assertNotNull(draft.validate(creating = false))
        assertNull(draft.copy(opening = "250.50").validate(creating = false))
        assertNotNull(draft.copy(opening = "250.50", suffix = "12345678").validate(creating = false))
        assertNotNull(draft.copy(opening = "250.50", name = " ").validate(creating = false))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnexpectedOwnerBeforeMapping() {
        position("first", "BANK", "1.00").forOwner("second")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnsupportedAccountType() {
        position("owner", "UNSUPPORTED", "0.00").forOwner("owner")
    }

    @Test
    fun archiveRetainsTheExactPosition() {
        val archived = position("owner", "BANK", "10.01", archivedAt = "2026-01-01T12:00:00Z")
            .forOwner("owner")
        assertNotNull(archived.archivedAt)
        assertEquals(1001L, archived.currentMinor)
    }

    private fun position(owner: String, kind: String, balance: String, archivedAt: String? = null) =
        AccountDto("id", owner, "Example", kind, "INR", balance, balance, null, "created", "updated", archivedAt)
}
