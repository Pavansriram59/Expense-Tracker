package com.financetracker.presentation.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class FinanceNavigationSelectionTest {
    @Test
    fun selectsOnlyTheMatchedTabIndex() {
        assertEquals(0, resolveSelectedTabIndex(matchedIndex = 0, hasDestination = true))
        assertEquals(2, resolveSelectedTabIndex(matchedIndex = 2, hasDestination = true))
    }

    @Test
    fun fallsBackToDashboardOnlyWhenDestinationIsNotYetKnown() {
        assertEquals(0, resolveSelectedTabIndex(matchedIndex = -1, hasDestination = false))
    }

    @Test
    fun selectsNoTabForUnmatchedSecondaryDestinations() {
        assertEquals(-1, resolveSelectedTabIndex(matchedIndex = -1, hasDestination = true))
    }
}
