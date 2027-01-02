package com.financetracker.presentation.navigation

import com.financetracker.presentation.screens.shouldShowTopBarProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test
    fun hidesNavigationWhenEditorRequestsFullFocus() {
        assertTrue(shouldShowNavigation(hideNavigationBar = false, matchedIndex = 1, hasDestination = true))
        assertTrue(shouldShowNavigation(hideNavigationBar = false, matchedIndex = -1, hasDestination = false))
        assertFalse(shouldShowNavigation(hideNavigationBar = false, matchedIndex = -1, hasDestination = true))
        assertFalse(shouldShowNavigation(hideNavigationBar = true, matchedIndex = 1, hasDestination = true))
        assertFalse(shouldShowNavigation(hideNavigationBar = true, matchedIndex = -1, hasDestination = false))
    }

    @Test
    fun showsProfileButtonOnlyOnRootMainTabs() {
        assertTrue(shouldShowTopBarProfile(hasBack = false, inDetailOrEditor = false))
        assertFalse(shouldShowTopBarProfile(hasBack = true, inDetailOrEditor = false))
        assertFalse(shouldShowTopBarProfile(hasBack = false, inDetailOrEditor = true))
        assertFalse(shouldShowTopBarProfile(hasBack = true, inDetailOrEditor = true))
    }
}
