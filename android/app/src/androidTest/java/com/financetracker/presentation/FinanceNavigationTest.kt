package com.financetracker.presentation

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.financetracker.presentation.navigation.FinanceNavigation
import com.financetracker.presentation.screens.PlaceholderScreen
import com.financetracker.presentation.theme.FinanceTheme
import com.financetracker.presentation.transactions.LedgerState
import com.financetracker.presentation.transactions.TransactionSyncStatus
import com.financetracker.R
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test

class FinanceNavigationTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun visitsEveryTabAndReturnsFromPendingTransactions() {
        compose.setContent { FinanceTheme(darkTheme = false) { TestNavigation() } }

        compose.onNodeWithText("Total balance").assertIsDisplayed()
        compose.onNode(hasText("Dashboard") and hasClickAction()).assertIsSelected()
        compose.onNode(hasText("Splits") and hasClickAction()).assertIsNotSelected()
        compose.onNodeWithContentDescription("Open profile and settings").assertIsDisplayed()
        compose.onNodeWithContentDescription("Search imported transactions and SMS").assertIsDisplayed()
        selectTab("Transactions", "No transactions yet")
        click("Pending Transactions")
        compose.onNodeWithText("Nothing to review").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("No transactions yet").assertIsDisplayed()
        selectTab("Splits", "Splits test route")
        compose.onNode(hasText("Dashboard") and hasClickAction()).assertIsNotSelected()
        selectTab("Budgets", "No budgets yet")
        selectTab("Dashboard", "Total balance")
        compose.onNodeWithContentDescription("Open profile and settings").performClick()
        compose.onNodeWithText("View the status of optional connections used to import transactions.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Total balance").assertIsDisplayed()
        click("Pending Transactions")
        compose.onNodeWithText("Nothing to review").assertIsDisplayed()
    }

    @Test
    fun followsConnectedAccountsFlowAndRestoresProfile() {
        compose.setContent { FinanceTheme(darkTheme = true) { TestNavigation() } }

        compose.onNodeWithContentDescription("Open profile and settings").performClick()
        click("Connected Accounts")
        click("Gmail connection")
        compose.onNodeWithText("Not connected").assertIsDisplayed()
        click("Synchronization status")
        compose.onNodeWithText("No transactions waiting to sync.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Not connected").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("View Gmail connection and import status.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("View the status of optional connections used to import transactions.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Total balance").assertIsDisplayed()
    }

    @Test
    fun switchingNightModeUpdatesThemeWithoutResettingNavigation() {
        val dark = mutableStateOf(false)
        var surface = Color.Unspecified
        compose.setContent {
            FinanceTheme(darkTheme = dark.value) {
                val color = MaterialTheme.colorScheme.surface
                SideEffect { surface = color }
                TestNavigation()
            }
        }

        click("Splits")
        val lightSurface = compose.runOnIdle { surface }
        compose.runOnIdle { dark.value = true }
        assertNotEquals(lightSurface, compose.runOnIdle { surface })
        compose.onNodeWithText("Splits test route").assertIsDisplayed()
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

@Composable
private fun TestNavigation() {
    FinanceNavigation(
        ledgerContent = { pending, onPending, _, onBack, _ ->
            if (pending) {
                PlaceholderScreen(R.string.pending_transactions, R.string.pending_empty, R.string.pending_description,
                    onBack = onBack)
            } else {
                PlaceholderScreen(R.string.transactions, R.string.transactions_empty, R.string.transactions_description,
                    action = R.string.pending_transactions, onAction = onPending, onBack = onBack)
            }
        },
        accountsContent = { _ -> Text("Accounts test route") },
        splitsContent = { _, _, _ -> Text("Splits test route") },
        syncContent = { transactions, back ->
            TransactionSyncStatus(LedgerState(signedIn = true), transactions, back)
        },
    )
}
