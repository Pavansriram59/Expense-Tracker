package com.financetracker.presentation

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.financetracker.presentation.navigation.FinanceNavigation
import com.financetracker.presentation.theme.FinanceTheme
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test

class FinanceNavigationTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun visitsEveryTabAndReturnsFromPendingTransactions() {
        compose.setContent { FinanceTheme(darkTheme = false) { FinanceNavigation { Text("Accounts test route") } } }

        compose.onNodeWithText("Total balance").assertIsDisplayed()
        selectTab("Transactions", "No transactions yet")
        click("Pending Transactions")
        compose.onNodeWithText("Nothing to review").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("No transactions yet").assertIsDisplayed()
        selectTab("Accounts", "Accounts test route")
        selectTab("Budgets", "No budgets yet")
        selectTab("Profile", "View the status of optional connections used to import transactions.")
        selectTab("Dashboard", "Total balance")
        click("Pending Transactions")
        compose.onNodeWithText("Nothing to review").assertIsDisplayed()
    }

    @Test
    fun followsConnectedAccountsFlowAndRestoresProfile() {
        compose.setContent { FinanceTheme(darkTheme = true) { FinanceNavigation { Text("Accounts test route") } } }

        click("Profile")
        click("Connected Accounts")
        click("Gmail connection")
        compose.onNodeWithText("Not connected").assertIsDisplayed()
        click("Synchronization status")
        compose.onNodeWithText("No synchronization activity").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Not connected").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("View Gmail connection and import status.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNode(hasText("Profile") and hasClickAction()).assertIsSelected()
    }

    @Test
    fun switchingNightModeUpdatesThemeWithoutResettingNavigation() {
        val dark = mutableStateOf(false)
        var surface = Color.Unspecified
        compose.setContent {
            FinanceTheme(darkTheme = dark.value) {
                val color = MaterialTheme.colorScheme.surface
                SideEffect { surface = color }
                FinanceNavigation { Text("Accounts test route") }
            }
        }

        click("Accounts")
        val lightSurface = compose.runOnIdle { surface }
        compose.runOnIdle { dark.value = true }
        assertNotEquals(lightSurface, compose.runOnIdle { surface })
        compose.onNodeWithText("Accounts test route").assertIsDisplayed()
    }

    private fun selectTab(tab: String, content: String) {
        click(tab)
        compose.onNode(hasText(tab) and hasClickAction()).assertIsSelected()
        compose.onNodeWithText(content).assertIsDisplayed()
    }

    private fun click(label: String) {
        compose.onNode(hasText(label) and hasClickAction()).performClick()
    }
}
