package com.financetracker.presentation

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.financetracker.domain.transactions.LedgerKind
import com.financetracker.presentation.theme.FinanceTheme
import com.financetracker.presentation.transactions.ConfirmImportedPayment
import com.financetracker.presentation.transactions.SourceBadges
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PaymentReviewTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun confirmsASharedExpenseOnlyAfterChoosingToSplitInDarkTheme() {
        var shared: Boolean? = null
        compose.setContent {
            FinanceTheme(darkTheme = true) {
                Column {
                    SourceBadges(listOf("SMS", "GMAIL"))
                    ConfirmImportedPayment(LedgerKind.EXPENSE, enabled = true) { shared = it }
                }
            }
        }
        compose.onNodeWithText("SMS").assertIsDisplayed()
        compose.onNodeWithText("Gmail").assertIsDisplayed()
        compose.onNodeWithText("Confirm and post").assertIsNotEnabled()
        compose.onNodeWithText("Yes, split it").performClick()
        compose.onNodeWithText("Only your share counts as spending", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Confirm and set up split").performClick()
        compose.runOnIdle { assertEquals(true, shared) }
    }

    @Test
    fun personalPaymentConfirmsWithoutStartingASplitInLightTheme() {
        var shared: Boolean? = null
        compose.setContent {
            FinanceTheme(darkTheme = false) {
                ConfirmImportedPayment(LedgerKind.EXPENSE, enabled = true) { shared = it }
            }
        }
        compose.onNodeWithText("No, just me").performClick()
        compose.onNodeWithText("Confirm and post").performClick()
        compose.runOnIdle { assertEquals(false, shared) }
    }
}
