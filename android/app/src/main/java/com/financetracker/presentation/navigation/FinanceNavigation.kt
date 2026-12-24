package com.financetracker.presentation.navigation

import androidx.annotation.StringRes
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.toRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.financetracker.R
import com.financetracker.presentation.screens.DashboardScreen
import com.financetracker.presentation.screens.PlaceholderScreen
import com.financetracker.presentation.screens.SettingsScreen

private data class Tab(val route: Any, @StringRes val label: Int, val icon: ImageVector)

private val Tabs = listOf(
    Tab(Dashboard, R.string.dashboard, Icons.Default.Home),
    Tab(Transactions, R.string.transactions, Icons.AutoMirrored.Filled.List),
    Tab(Accounts, R.string.accounts, Icons.Default.AccountBox),
    Tab(Budgets, R.string.budgets, Icons.Default.DateRange),
    Tab(Profile, R.string.profile, Icons.Default.Person),
)

@Composable
internal fun FinanceNavigation(
    ledgerContent: @Composable (Boolean, () -> Unit, () -> Unit, () -> Unit, (String) -> Unit) -> Unit,
    accountsContent: @Composable () -> Unit,
    splitsContent: @Composable (String?, () -> Unit, () -> Unit) -> Unit = { _, _, _ -> },
    dashboardContent: @Composable (() -> Unit, () -> Unit, () -> Unit, () -> Unit, () -> Unit) -> Unit =
        { pending, splits, _, _, _ -> DashboardScreen(onPending = pending, onSplits = splits) },
    budgetsContent: @Composable (() -> Unit, () -> Unit) -> Unit =
        { _, _ -> PlaceholderScreen(R.string.budgets, R.string.budgets_empty, R.string.budgets_description) },
    goalsContent: @Composable (() -> Unit, () -> Unit, (String, String) -> Unit) -> Unit = { _, _, _ -> },
    historyContent: @Composable (String, String, () -> Unit, () -> Unit) -> Unit = { _, _, _, _ -> },
    analyticsContent: @Composable (() -> Unit, () -> Unit) -> Unit = { _, _ -> },
    recurringContent: @Composable (() -> Unit, () -> Unit) -> Unit = { _, _ -> },
    syncContent: @Composable (() -> Unit, () -> Unit) -> Unit,
    gmailContent: @Composable (() -> Unit, () -> Unit, () -> Unit, () -> Unit) -> Unit =
        { _, _, sync, back ->
            PlaceholderScreen(R.string.gmail_connection, R.string.gmail_disconnected, R.string.gmail_description,
                action = R.string.synchronization, onAction = sync, onBack = back)
        },
) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    val onAccounts: () -> Unit = {
        nav.navigate(Accounts) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    val onPending: () -> Unit = { nav.navigate(PendingTransactions) }
    val onSplit: (String) -> Unit = { nav.navigate(SplitExpenses(it)) }
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            if (destination == null || Tabs.any { destination.hasRoute(it.route::class) }) {
                FinanceBottomBar(destination) { tab ->
                    nav.navigate(tab.route) {
                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }
        },
    ) { padding ->
        val back: () -> Unit = { nav.popBackStack() }
        NavHost(
            navController = nav,
            startDestination = Dashboard,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
        ) {
            composable<Dashboard> {
                dashboardContent(onPending, { nav.navigate(SplitExpenses()) }, onAccounts, { nav.navigate(Analytics) },
                    { nav.navigate(RecurringPayments) })
            }
            composable<SplitExpenses> { splitsContent(it.toRoute<SplitExpenses>().transactionId, onAccounts, back) }
            composable<Transactions> { ledgerContent(false, onPending, onAccounts, back, onSplit) }
            composable<Accounts> { accountsContent() }
            composable<Budgets> {
                budgetsContent(onAccounts) { nav.navigate(SavingsGoals) }
            }
            composable<SavingsGoals> {
                goalsContent(onAccounts, back) { id, currency -> nav.navigate(ContributionHistory(id, currency)) }
            }
            composable<ContributionHistory> {
                val history = it.toRoute<ContributionHistory>()
                historyContent(history.goalId, history.currency, onAccounts, back)
            }
            composable<Analytics> { analyticsContent(onAccounts, back) }
            composable<RecurringPayments> { recurringContent(onAccounts, back) }
            composable<Profile> {
                SettingsScreen(R.string.profile, R.string.connected_accounts, R.string.connected_accounts_hint,
                    onAction = { nav.navigate(ConnectedAccounts) })
            }
            composable<ConnectedAccounts> {
                SettingsScreen(R.string.connected_accounts, R.string.gmail_connection, R.string.gmail_hint,
                    onAction = { nav.navigate(GmailConnection) }, onBack = back)
            }
            composable<GmailConnection> {
                gmailContent(onPending, onAccounts, { nav.navigate(Synchronization) }, back)
            }
            composable<Synchronization> {
                syncContent({ nav.navigate(Transactions) { launchSingleTop = true } }, back)
            }
            composable<PendingTransactions> { ledgerContent(true, onPending, onAccounts, back, onSplit) }
        }
    }
}

@Composable
private fun FinanceBottomBar(destination: NavDestination?, onSelect: (Tab) -> Unit) {
    NavigationBar(windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)) {
        Tabs.forEach { tab ->
            NavigationBarItem(
                selected = destination?.hasRoute(tab.route::class) ?: (tab.route == Dashboard),
                onClick = { onSelect(tab) },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = { Text(stringResource(tab.label), textAlign = TextAlign.Center) },
            )
        }
    }
}
