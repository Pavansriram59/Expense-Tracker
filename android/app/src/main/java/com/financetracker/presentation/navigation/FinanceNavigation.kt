package com.financetracker.presentation.navigation

import androidx.annotation.StringRes
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.toRoute
import com.financetracker.presentation.screens.DashboardScreen
import com.financetracker.presentation.screens.FinanceScreen
import com.financetracker.presentation.screens.PlaceholderScreen
import com.financetracker.presentation.screens.SettingsLink
import com.financetracker.presentation.screens.SettingsScreen
import com.financetracker.R

private data class Tab(val route: Any, @StringRes val label: Int, val icon: ImageVector)

private val Tabs = listOf(
    Tab(Dashboard, R.string.dashboard, Icons.Default.Home),
    Tab(Transactions, R.string.transactions, Icons.AutoMirrored.Filled.List),
    Tab(Accounts, R.string.accounts, Icons.Default.AccountBox),
    Tab(Budgets, R.string.budgets, Icons.Default.DateRange),
)

@Composable
internal fun FinanceNavigation(
    ledgerContent: @Composable (Boolean, () -> Unit, () -> Unit, () -> Unit, (String) -> Unit) -> Unit,
    accountsContent: @Composable () -> Unit,
    splitsContent: @Composable (String?, () -> Unit, () -> Unit) -> Unit = { _, _, _ -> },
    dashboardContent: @Composable (() -> Unit, () -> Unit, () -> Unit, () -> Unit, () -> Unit, () -> Unit, () -> Unit) -> Unit =
        { pending, splits, _, _, _, profile, search ->
            DashboardScreen(onPending = pending, onSplits = splits, onProfile = profile, onSearch = search)
        },
    searchContent: @Composable (() -> Unit, () -> Unit, () -> Unit, () -> Unit, () -> Unit) -> Unit = { _, _, _, _, _ -> },
    budgetsContent: @Composable (() -> Unit, () -> Unit) -> Unit =
        { _, _ -> PlaceholderScreen(R.string.budgets, R.string.budgets_empty, R.string.budgets_description) },
    goalsContent: @Composable (() -> Unit, () -> Unit, (String, String) -> Unit) -> Unit = { _, _, _ -> },
    historyContent: @Composable (String, String, () -> Unit, () -> Unit) -> Unit = { _, _, _, _ -> },
    analyticsContent: @Composable (() -> Unit, () -> Unit) -> Unit = { _, _ -> },
    recurringContent: @Composable (() -> Unit, () -> Unit) -> Unit = { _, _ -> },
    syncContent: @Composable (() -> Unit, () -> Unit) -> Unit,
    profileContent: @Composable (() -> Unit) -> Unit = {},
    gmailContent: @Composable (() -> Unit, () -> Unit, () -> Unit, () -> Unit) -> Unit =
        { _, _, sync, back ->
            PlaceholderScreen(R.string.gmail_connection, R.string.gmail_disconnected, R.string.gmail_description,
                action = R.string.synchronization, onAction = sync, onBack = back)
        },
    returnToDashboard: Boolean = false,
    onReturnedToDashboard: () -> Unit = {},
) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    val selectTab: (Any) -> Unit = { route ->
        nav.navigate(route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    LaunchedEffect(returnToDashboard) {
        if (returnToDashboard) {
            selectTab(Dashboard)
            onReturnedToDashboard()
        }
    }
    val onAccounts: () -> Unit = { selectTab(Accounts) }
    val onTransactions: () -> Unit = { selectTab(Transactions) }
    val onPending: () -> Unit = { nav.navigate(PendingTransactions) { launchSingleTop = true } }
    val onProfile: () -> Unit = { nav.navigate(Profile) { launchSingleTop = true } }
    val onSearch: () -> Unit = { nav.navigate(ImportSearch) { launchSingleTop = true } }
    val onSplit: (String) -> Unit = { nav.navigate(SplitExpenses(it)) }
    val back: () -> Unit = { nav.popBackStack() }
    FinanceShell(destination, { selectTab(it.route) }) { contentModifier ->
        NavHost(
            navController = nav,
            startDestination = Dashboard,
            modifier = contentModifier,
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
        ) {
            composable<Dashboard> {
                dashboardContent(
                    onPending,
                    { nav.navigate(SplitExpenses()) },
                    onAccounts,
                    { nav.navigate(Analytics) },
                    { nav.navigate(RecurringPayments) },
                    onProfile,
                    onSearch,
                )
            }
            composable<ImportSearch> {
                searchContent(onAccounts, onPending, onTransactions, onPending, back)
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
                FinanceScreen(R.string.settings, onBack = back) {
                    profileContent(onAccounts)
                    SettingsLink(stringResource(R.string.connected_accounts), stringResource(R.string.connected_accounts_hint)) {
                        nav.navigate(ConnectedAccounts)
                    }
                    SettingsLink(stringResource(R.string.synchronization), stringResource(R.string.sync_settings_hint)) {
                        nav.navigate(Synchronization)
                    }
                }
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
private fun FinanceShell(
    destination: NavDestination?,
    onSelect: (Tab) -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    val showNavigation = destination == null || Tabs.any { destination.hasRoute(it.route::class) }
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 840.dp
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail && showNavigation && !keyboardVisible) FinanceBottomBar(destination, onSelect)
            },
        ) { padding ->
            Row(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                if (useRail && showNavigation) FinanceRail(destination, onSelect)
                content(Modifier.weight(1f))
            }
        }
    }
}

/** Resolves strictly at most one active tab index so two tabs can never highlight simultaneously. */
internal fun resolveSelectedTabIndex(matchedIndex: Int, hasDestination: Boolean): Int =
    when {
        matchedIndex >= 0 -> matchedIndex
        !hasDestination -> 0
        else -> -1
    }

@Composable
private fun FinanceRail(destination: NavDestination?, onSelect: (Tab) -> Unit) {
    val selectedIndex = resolveSelectedTabIndex(
        matchedIndex = Tabs.indexOfFirst { destination?.hasRoute(it.route::class) == true },
        hasDestination = destination != null,
    )
    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
        Tabs.forEachIndexed { index, tab ->
            NavigationRailItem(
                selected = index == selectedIndex,
                onClick = { onSelect(tab) },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = { Text(stringResource(tab.label), style = MaterialTheme.typography.labelSmall) },
            )
        }
    }
}

@Composable
private fun FinanceBottomBar(destination: NavDestination?, onSelect: (Tab) -> Unit) {
    val selectedIndex = resolveSelectedTabIndex(
        matchedIndex = Tabs.indexOfFirst { destination?.hasRoute(it.route::class) == true },
        hasDestination = destination != null,
    )
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
    ) {
        Tabs.forEachIndexed { index, tab ->
            NavigationBarItem(
                selected = index == selectedIndex,
                onClick = { onSelect(tab) },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = { Text(stringResource(tab.label), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall) },
                alwaysShowLabel = true,
            )
        }
    }
}
