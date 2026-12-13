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
internal fun FinanceNavigation() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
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
            composable<Dashboard> { DashboardScreen(onPending = { nav.navigate(PendingTransactions) }) }
            composable<Transactions> {
                PlaceholderScreen(R.string.transactions, R.string.transactions_empty, R.string.transactions_description,
                    action = R.string.pending_transactions, onAction = { nav.navigate(PendingTransactions) })
            }
            composable<Accounts> {
                PlaceholderScreen(R.string.accounts, R.string.accounts_empty, R.string.accounts_description)
            }
            composable<Budgets> {
                PlaceholderScreen(R.string.budgets, R.string.budgets_empty, R.string.budgets_description)
            }
            composable<Profile> {
                SettingsScreen(R.string.profile, R.string.connected_accounts, R.string.connected_accounts_hint,
                    onAction = { nav.navigate(ConnectedAccounts) })
            }
            composable<ConnectedAccounts> {
                SettingsScreen(R.string.connected_accounts, R.string.gmail_connection, R.string.gmail_hint,
                    onAction = { nav.navigate(GmailConnection) }, onBack = back)
            }
            composable<GmailConnection> {
                PlaceholderScreen(R.string.gmail_connection, R.string.gmail_disconnected, R.string.gmail_description,
                    action = R.string.synchronization, onAction = { nav.navigate(Synchronization) }, onBack = back)
            }
            composable<Synchronization> {
                PlaceholderScreen(R.string.synchronization, R.string.sync_idle, R.string.sync_description, onBack = back)
            }
            composable<PendingTransactions> {
                PlaceholderScreen(R.string.pending_transactions, R.string.pending_empty, R.string.pending_description,
                    onBack = back)
            }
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
