package com.financetracker.presentation

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.presentation.navigation.FinanceNavigation
import com.financetracker.presentation.accounts.AccountsRoute
import com.financetracker.presentation.accounts.AccountsViewModel
import com.financetracker.presentation.splits.SplitsRoute
import com.financetracker.presentation.splits.SplitsViewModel
import com.financetracker.presentation.theme.FinanceTheme
import com.financetracker.presentation.transactions.LedgerRoute
import com.financetracker.presentation.transactions.LedgerViewModel
import dagger.hilt.android.AndroidEntryPoint

/** Launches the Compose app shell and collects its state with the activity lifecycle. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private val accountsViewModel: AccountsViewModel by viewModels()
    private val ledgerViewModel: LedgerViewModel by viewModels()
    private val splitsViewModel: SplitsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val session by accountsViewModel.activeSession.collectAsStateWithLifecycle()
            LaunchedEffect(session) {
                ledgerViewModel.bind(session, accountsViewModel::expireSession)
                splitsViewModel.bind(session, accountsViewModel::expireSession)
            }
            FinanceTheme {
                when (uiState) {
                    MainUiState.Ready -> FinanceNavigation(
                        ledgerContent = { pending, onPending, onAccounts, onBack, onSplit ->
                            LedgerRoute(ledgerViewModel, pending, onPending, onAccounts, onBack, onSplit)
                        },
                        accountsContent = { AccountsRoute(accountsViewModel) },
                        splitsContent = { transactionId, onAccounts, onBack ->
                            SplitsRoute(splitsViewModel, onAccounts, transactionId) {
                                accountsViewModel.refresh()
                                onBack()
                            }
                        },
                    )
                }
            }
        }
    }
}
