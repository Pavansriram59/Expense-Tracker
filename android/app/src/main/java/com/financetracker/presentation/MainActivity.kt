package com.financetracker.presentation

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.presentation.navigation.FinanceNavigation
import com.financetracker.presentation.ingestion.GmailSyncRoute
import com.financetracker.presentation.ingestion.GmailSyncViewModel
import com.financetracker.presentation.accounts.AccountsRoute
import com.financetracker.presentation.accounts.AccountsViewModel
import com.financetracker.presentation.planning.AnalyticsRoute
import com.financetracker.presentation.planning.BudgetsRoute
import com.financetracker.presentation.planning.GoalsRoute
import com.financetracker.presentation.planning.HistoryRoute
import com.financetracker.presentation.planning.PlanningDashboardRoute
import com.financetracker.presentation.planning.PlanningViewModel
import com.financetracker.presentation.planning.RecurringRoute
import com.financetracker.data.planning.BillNotifications
import com.financetracker.presentation.splits.SplitsRoute
import com.financetracker.presentation.splits.SplitsViewModel
import com.financetracker.presentation.theme.FinanceTheme
import com.financetracker.presentation.transactions.LedgerRoute
import com.financetracker.presentation.transactions.LedgerViewModel
import com.financetracker.presentation.transactions.TransactionSyncStatus
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Launches the Compose app shell and collects its state with the activity lifecycle. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject internal lateinit var billNotifications: BillNotifications
    private val viewModel: MainViewModel by viewModels()
    private val accountsViewModel: AccountsViewModel by viewModels()
    private val ledgerViewModel: LedgerViewModel by viewModels()
    private val splitsViewModel: SplitsViewModel by viewModels()
    private val planningViewModel: PlanningViewModel by viewModels()
    private val gmailViewModel: GmailSyncViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        consumeGmailReturn(intent)
        enableEdgeToEdge()
        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val session by accountsViewModel.activeSession.collectAsStateWithLifecycle()
            LaunchedEffect(session) {
                if (session == null) billNotifications.clearVisible()
                ledgerViewModel.bind(session, accountsViewModel::expireSession)
                splitsViewModel.bind(session, accountsViewModel::expireSession)
                planningViewModel.bind(session, accountsViewModel::expireSession)
                gmailViewModel.bind(session, accountsViewModel::expireSession)
            }
            FinanceTheme {
                when (uiState) {
                    MainUiState.Ready -> FinanceNavigation(
                        ledgerContent = { pending, onPending, onAccounts, onBack, onSplit ->
                            LedgerRoute(ledgerViewModel, pending, onPending, onAccounts, onBack, onSplit)
                        },
                        accountsContent = { AccountsRoute(accountsViewModel) },
                        dashboardContent = { pending, splits, accounts, analytics, recurring ->
                            PlanningDashboardRoute(planningViewModel, pending, splits, accounts, analytics, recurring)
                        },
                        budgetsContent = { accounts, goals -> BudgetsRoute(planningViewModel, accounts, goals) },
                        goalsContent = { accounts, back, history ->
                            GoalsRoute(planningViewModel, accounts, back) { history(it.id, it.currency) }
                        },
                        historyContent = { id, currency, accounts, back ->
                            HistoryRoute(planningViewModel, id, currency, accounts, back)
                        },
                        analyticsContent = { accounts, back -> AnalyticsRoute(planningViewModel, accounts, back) },
                        recurringContent = { accounts, back -> RecurringRoute(planningViewModel, accounts, back) },
                        syncContent = { transactions, back ->
                            val ledgerState by ledgerViewModel.state.collectAsStateWithLifecycle()
                            TransactionSyncStatus(ledgerState, transactions, back)
                        },
                        gmailContent = { pending, accounts, sync, back ->
                            GmailSyncRoute(gmailViewModel, pending, accounts, sync, back)
                        },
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        consumeGmailReturn(intent)
    }

    private fun consumeGmailReturn(incoming: Intent) {
        if (incoming.action != Intent.ACTION_VIEW) return
        val callback = incoming.dataString ?: return
        // Do not save the one-time opaque result in activity state or logs.
        incoming.data = null
        gmailViewModel.acceptReturn(callback)
    }
}
