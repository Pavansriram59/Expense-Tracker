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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.financetracker.presentation.components.BudgetsPieIcon
import com.financetracker.presentation.components.DashboardGridIcon
import com.financetracker.presentation.components.SplitBranchIcon
import com.financetracker.presentation.components.TransactionsReceiptIcon
import com.financetracker.presentation.screens.Appearance
import com.financetracker.presentation.screens.DashboardScreen
import com.financetracker.presentation.screens.FinanceScreen
import com.financetracker.presentation.screens.PlaceholderScreen
import com.financetracker.presentation.screens.SettingsContent
import com.financetracker.R

private data class Tab(val route: Any, @StringRes val label: Int, val icon: ImageVector)

private val Tabs = listOf(
    Tab(Dashboard, R.string.dashboard, DashboardGridIcon),
    Tab(Transactions(), R.string.transactions, TransactionsReceiptIcon),
    Tab(SplitExpenses(), R.string.splits_tab, SplitBranchIcon),
    Tab(Budgets, R.string.budgets, BudgetsPieIcon),
)

@Composable
internal fun FinanceNavigation(
    ledgerContent: @Composable (Boolean, () -> Unit, () -> Unit, (() -> Unit)?, (String) -> Unit) -> Unit,
    accountsContent: @Composable (() -> Unit) -> Unit,
    splitsContent: @Composable (String?, () -> Unit, (() -> Unit)?, (String) -> Unit, (String) -> Unit) -> Unit = { _, _, _, _, _ -> },
    friendDetailContent: @Composable (String, () -> Unit) -> Unit = { _, _ -> },
    groupChatContent: @Composable (String, () -> Unit, () -> Unit) -> Unit = { _, _, _ -> },
    groupDetailsContent: @Composable (String, () -> Unit, () -> Unit) -> Unit = { _, _, _ -> },
    dashboardContent: @Composable (() -> Unit, () -> Unit, () -> Unit, () -> Unit, (String?) -> Unit, () -> Unit, () -> Unit, () -> Unit, () -> Unit) -> Unit =
        { pending, splits, _, _, _, _, profile, search, _ ->
            DashboardScreen(onPending = pending, onSplits = splits, onProfile = profile, onSearch = search)
        },
    insightsContent: @Composable (String?, () -> Unit, () -> Unit, (String, String, String) -> Unit, () -> Unit) -> Unit = { _, _, _, _, _ -> },
    categoryTransactionsContent: @Composable (String, String, String, () -> Unit, () -> Unit, () -> Unit) -> Unit = { _, _, _, _, _, _ -> },
    manualTransactionContent: @Composable (() -> Unit, () -> Unit) -> Unit = { _, _ -> },
    searchContent: @Composable (() -> Unit, () -> Unit, () -> Unit, () -> Unit, () -> Unit) -> Unit = { _, _, _, _, _ -> },
    budgetsContent: @Composable (() -> Unit, () -> Unit) -> Unit =
        { _, _ -> PlaceholderScreen(R.string.budgets, R.string.budgets_empty, R.string.budgets_description) },
    goalsContent: @Composable (() -> Unit, () -> Unit, (String, String) -> Unit) -> Unit = { _, _, _ -> },
    historyContent: @Composable (String, String, () -> Unit, () -> Unit) -> Unit = { _, _, _, _ -> },
    recurringContent: @Composable (() -> Unit, () -> Unit) -> Unit = { _, _ -> },
    profileContent: @Composable (() -> Unit, () -> Unit, () -> Unit, () -> Unit) -> Unit =
        { onAccounts, onGmail, onPending, onOpenTransactions ->
            SettingsContent(
                signedIn = true,
                restoring = false,
                busy = false,
                error = null,
                appearance = Appearance.SYSTEM,
                gmailStatus = null,
                pendingSyncCount = 0,
                onAppearance = {},
                onAccounts = onAccounts,
                onGmail = onGmail,
                onPending = onPending,
                onOpenTransactions = onOpenTransactions,
                onSignOut = {},
            )
        },
    gmailContent: @Composable (() -> Unit, () -> Unit) -> Unit =
        { _, back ->
            PlaceholderScreen(R.string.gmail_connection, R.string.gmail_disconnected, R.string.gmail_description,
                onBack = back)
        },
    returnToDashboard: Boolean = false,
    onReturnedToDashboard: () -> Unit = {},
    hideNavigationBar: Boolean = false,
) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    var transactionsFromDashboard by rememberSaveable { mutableStateOf(false) }
    val selectTab: (Any) -> Unit = { route ->
        if (route is Transactions || route == Dashboard) {
            transactionsFromDashboard = false
        }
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
    val onAccounts: () -> Unit = { nav.navigate(Accounts) { launchSingleTop = true } }
    val onTransactionsFromDashboard: () -> Unit = {
        transactionsFromDashboard = true
        nav.navigate(Transactions()) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    val onSplits: () -> Unit = { selectTab(SplitExpenses()) }
    val onPending: () -> Unit = {
        transactionsFromDashboard = false
        nav.navigate(Transactions(needsReviewOnly = true)) { launchSingleTop = true }
    }
    val onProfile: () -> Unit = { nav.navigate(Profile) { launchSingleTop = true } }
    val onSearch: () -> Unit = { nav.navigate(ImportSearch) { launchSingleTop = true } }
    val onSplit: (String) -> Unit = { nav.navigate(SplitExpenses(it)) }
    val back: () -> Unit = { nav.popBackStack() }
    FinanceShell(destination, { selectTab(it.route) }, hideNavigationBar) { contentModifier ->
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
                    onSplits,
                    onAccounts,
                    onTransactionsFromDashboard,
                    { month -> nav.navigate(Insights(month)) { launchSingleTop = true } },
                    { nav.navigate(RecurringPayments) },
                    onProfile,
                    onSearch,
                    { nav.navigate(ManualTransaction) { launchSingleTop = true } },
                )
            }
            composable<Insights> {
                insightsContent(
                    it.toRoute<Insights>().month,
                    onAccounts,
                    { selectTab(Budgets) },
                    { category, start, end ->
                        nav.navigate(CategoryTransactions(category, start, end)) { launchSingleTop = true }
                    },
                    back,
                )
            }
            composable<CategoryTransactions> {
                val route = it.toRoute<CategoryTransactions>()
                categoryTransactionsContent(
                    route.category,
                    route.start,
                    route.end,
                    onTransactionsFromDashboard,
                    onAccounts,
                    back,
                )
            }
            composable<ManualTransaction> {
                manualTransactionContent(onAccounts, back)
            }
            composable<ImportSearch> {
                searchContent(onAccounts, onPending, { selectTab(Transactions()) }, onPending, back)
            }
            composable<SplitExpenses> {
                val txId = it.toRoute<SplitExpenses>().transactionId
                splitsContent(
                    txId,
                    onAccounts,
                    back.takeIf { txId != null },
                    { friendId -> nav.navigate(FriendDetail(friendId)) { launchSingleTop = true } },
                    { groupId -> nav.navigate(GroupChat(groupId)) { launchSingleTop = true } },
                )
            }
            composable<FriendDetail> {
                val id = it.toRoute<FriendDetail>().friendId
                friendDetailContent(id, back)
            }
            composable<GroupChat> {
                val id = it.toRoute<GroupChat>().groupId
                groupChatContent(id, back) { nav.navigate(GroupDetails(id)) { launchSingleTop = true } }
            }
            composable<GroupDetails> {
                val id = it.toRoute<GroupDetails>().groupId
                groupDetailsContent(id, back) {
                    nav.popBackStack<SplitExpenses>(inclusive = false)
                }
            }
            composable<Transactions> {
                val route = it.toRoute<Transactions>()
                val txBack: (() -> Unit)? = when {
                    route.needsReviewOnly -> back
                    transactionsFromDashboard -> {
                        {
                            transactionsFromDashboard = false
                            selectTab(Dashboard)
                        }
                    }
                    else -> null
                }
                ledgerContent(route.needsReviewOnly, onPending, onAccounts, txBack, onSplit)
            }
            composable<Accounts> { accountsContent(back) }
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
            composable<RecurringPayments> { recurringContent(onAccounts, back) }
            composable<Profile> {
                FinanceScreen(R.string.settings, onBack = back) {
                    profileContent(
                        onAccounts,
                        { nav.navigate(GmailConnection) { launchSingleTop = true } },
                        onPending,
                        { selectTab(Transactions()) },
                    )
                }
            }
            composable<GmailConnection> {
                gmailContent(onAccounts, back)
            }
        }
    }
}

private fun matchedTabIndex(destination: NavDestination?): Int =
    when {
        destination == null -> -1
        destination.hasRoute(Insights::class) || destination.hasRoute(CategoryTransactions::class) -> 0
        else -> Tabs.indexOfFirst { destination.hasRoute(it.route::class) }
    }

@Composable
private fun FinanceShell(
    destination: NavDestination?,
    onSelect: (Tab) -> Unit,
    hideNavigationBar: Boolean = false,
    content: @Composable (Modifier) -> Unit,
) {
    val showNavigation = shouldShowNavigation(
        hideNavigationBar = hideNavigationBar,
        matchedIndex = matchedTabIndex(destination),
        hasDestination = destination != null,
    )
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

/** Hides bottom nav/rail during focused editors or unmatched secondary routes. */
internal fun shouldShowNavigation(
    hideNavigationBar: Boolean,
    matchedIndex: Int,
    hasDestination: Boolean,
): Boolean = !hideNavigationBar && (!hasDestination || matchedIndex >= 0)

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
        matchedIndex = matchedTabIndex(destination),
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
        matchedIndex = matchedTabIndex(destination),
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
