package com.financetracker.presentation

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.presentation.navigation.FinanceNavigation
import com.financetracker.presentation.accounts.AccountsRoute
import com.financetracker.presentation.accounts.AccountsViewModel
import com.financetracker.presentation.theme.FinanceTheme
import dagger.hilt.android.AndroidEntryPoint

/** Launches the Compose app shell and collects its state with the activity lifecycle. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private val accountsViewModel: AccountsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            FinanceTheme {
                when (uiState) {
                    MainUiState.Ready -> FinanceNavigation { AccountsRoute(accountsViewModel) }
                }
            }
        }
    }
}
