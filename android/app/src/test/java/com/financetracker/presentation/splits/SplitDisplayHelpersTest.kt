package com.financetracker.presentation.splits

import com.financetracker.domain.splits.Friend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitDisplayHelpersTest {
    @Test
    fun initialsHandleSingleMultiAndBlankNames() {
        assertEquals("R", friendInitials("Rahul"))
        assertEquals("AR", friendInitials("  asha   rao "))
        assertEquals("?", friendInitials("   "))
    }

    @Test
    fun pluralizeUsesSingularOnlyForOne() {
        assertEquals("0 bills", pluralize(0, "bill"))
        assertEquals("1 member", pluralize(1, "member"))
        assertEquals("2 bills", pluralize(2, "bill"))
    }

    @Test
    fun owedByCurrencyAggregatesExactlyWithoutMixingCurrencies() {
        val friends = listOf(
            Friend("1", "Rahul", archived = false, balances = mapOf("INR" to "125.50", "USD" to "10.00")),
            Friend("2", "Asha", archived = true, balances = mapOf("INR" to "74.50", "USD" to "0.00")),
            Friend("3", "Zero", archived = false, balances = mapOf("INR" to "0.00")),
        )
        assertEquals(mapOf("INR" to "200.00", "USD" to "10.00"), owedByCurrency(friends))
        assertTrue(hasPositiveBalance(friends[0]))
        assertFalse(hasPositiveBalance(friends[2]))
        assertEquals("INR" to "125.50", primaryFriendBalance(friends[0]))
        assertNull(primaryFriendBalance(friends[2]))
    }

    @Test
    fun shouldShowAllFriendsButtonOnlyForArchivedOrFivePlusActive() {
        fun f(id: String, archived: Boolean = false) = Friend(id, "F$id", archived, emptyMap())
        assertFalse(shouldShowAllFriendsButton(emptyList()))
        assertFalse(shouldShowAllFriendsButton(listOf(f("1"))))
        assertFalse(shouldShowAllFriendsButton((1..4).map { f("$it") }))
        assertTrue(shouldShowAllFriendsButton((1..5).map { f("$it") }))
        assertTrue(shouldShowAllFriendsButton(listOf(f("1"), f("2", archived = true))))
    }
}
