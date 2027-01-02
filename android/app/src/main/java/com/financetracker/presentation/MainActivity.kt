package com.financetracker.presentation

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModelProvider
import com.financetracker.BuildConfig
import com.financetracker.data.ingestion.SmsIngestionPreferences
import com.financetracker.data.planning.BillNotifications
import com.financetracker.presentation.accounts.AccountsRoute
import com.financetracker.presentation.accounts.AccountsViewModel
import com.financetracker.presentation.accounts.AuthScreen
import com.financetracker.presentation.accounts.RestoringSessionScreen
import com.financetracker.presentation.ingestion.GmailSyncRoute
import com.financetracker.presentation.ingestion.GmailSyncViewModel
import com.financetracker.presentation.ingestion.rememberSmsPermissionRequester
import com.financetracker.presentation.navigation.FinanceNavigation
import com.financetracker.presentation.planning.BudgetsRoute
import com.financetracker.presentation.planning.CategoryTransactionsRoute
import com.financetracker.presentation.planning.GoalsRoute
import com.financetracker.presentation.planning.HistoryRoute
import com.financetracker.presentation.planning.InsightsRoute
import com.financetracker.presentation.planning.PlanningDashboardRoute
import com.financetracker.presentation.planning.PlanningViewModel
import com.financetracker.presentation.planning.RecurringRoute
import com.financetracker.domain.accounts.AccountType
import com.financetracker.presentation.screens.Appearance
import com.financetracker.presentation.screens.CreditCardsDeck
import com.financetracker.presentation.screens.ProfilePreferences
import com.financetracker.presentation.screens.RecentTransactionsCard
import com.financetracker.presentation.screens.SavingsAccountsDeck
import com.financetracker.presentation.screens.summarizeDashboardAccounts
import com.financetracker.presentation.splits.FriendDetailRoute
import com.financetracker.presentation.splits.GroupChatRoute
import com.financetracker.presentation.splits.GroupDetailsRoute
import com.financetracker.presentation.splits.SplitsRoute
import com.financetracker.presentation.splits.SplitsViewModel
import com.financetracker.presentation.theme.FinanceTheme
import com.financetracker.domain.transactions.Posting
import com.financetracker.presentation.transactions.CategoryPickerSheet
import com.financetracker.presentation.transactions.ImportSearchRoute
import com.financetracker.presentation.transactions.ImportSearchViewModel
import com.financetracker.presentation.transactions.LedgerPanel
import com.financetracker.presentation.transactions.LedgerRoute
import com.financetracker.presentation.transactions.LedgerViewModel
import com.financetracker.presentation.transactions.ManualTransactionRoute
import com.financetracker.presentation.transactions.PendingReviewCountBadge
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Launches the Compose app shell and collects its state with the activity lifecycle. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject internal lateinit var billNotifications: BillNotifications
    @Inject internal lateinit var smsPreferences: SmsIngestionPreferences
    private val viewModel: MainViewModel by viewModels()
    private val accountsViewModel: AccountsViewModel by viewModels()
    private val ledgerViewModel: LedgerViewModel by viewModels()
    private val importSearchViewModel: ImportSearchViewModel by viewModels()
    private val splitsViewModel: SplitsViewModel by viewModels()
    private val planningViewModel: PlanningViewModel by viewModels()
    private val dashboardBreakdown by lazy { ViewModelProvider(this)["dashboard-breakdown", PlanningViewModel::class.java] }
    private val gmailViewModel: GmailSyncViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        consumeGmailReturn(intent)
        enableEdgeToEdge()
        val preferences = getSharedPreferences("appearance", MODE_PRIVATE)
        setContent {
            var appearance by remember { mutableStateOf(Appearance.fromPreference(preferences.getString("theme", null))) }
            val dark = when (appearance) {
                Appearance.SYSTEM -> isSystemInDarkTheme()
                Appearance.LIGHT -> false
                Appearance.DARK -> true
            }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val accountsState by accountsViewModel.state.collectAsStateWithLifecycle()
            val session by accountsViewModel.activeSession.collectAsStateWithLifecycle()
            val gmailState by gmailViewModel.state.collectAsStateWithLifecycle()
            LaunchedEffect(session) {
                if (session == null) billNotifications.clearVisible()
                ledgerViewModel.bind(session, accountsViewModel::expireSession)
                importSearchViewModel.bind(session)
                splitsViewModel.bind(session, accountsViewModel::expireSession)
                planningViewModel.bind(session, accountsViewModel::expireSession)
                dashboardBreakdown.bind(session, accountsViewModel::expireSession)
                gmailViewModel.bind(session, accountsViewModel::expireSession)
            }
            FinanceTheme(darkTheme = dark) {
                when {
                    uiState != MainUiState.Ready || accountsState.restoring -> RestoringSessionScreen()
                    !accountsState.signedIn -> AuthScreen(
                        state = accountsState,
                        onModeChange = accountsViewModel::clearAuthFeedback,
                        onSignIn = accountsViewModel::signIn,
                        onRegister = accountsViewModel::register,
                    )
                    else -> key(session?.owner) {
                        val ledgerState by ledgerViewModel.state.collectAsStateWithLifecycle()
                        FinanceNavigation(
                            ledgerContent = { pending, onPending, onAccounts, onBack, onSplit, onProfile ->
                                LedgerRoute(ledgerViewModel, pending, onPending, onAccounts, onBack, onSplit, onProfile)
                            },
                            accountsContent = { back -> AccountsRoute(accountsViewModel, onBack = back) },
                            dashboardContent = { pending, splits, accounts, transactions, onInsights, recurring, profile, search, onAdd ->
                                val dashboardAccountsSummary = remember(accountsState.accounts) {
                                    summarizeDashboardAccounts(accountsState.accounts)
                                }
                                PlanningDashboardRoute(
                                    planningViewModel, pending, splits, accounts, onInsights, recurring, dashboardBreakdown,
                                    onProfile = profile,
                                    onSearch = search,
                                    savingsDeck = { liveBalance ->
                                        SavingsAccountsDeck(
                                            summary = dashboardAccountsSummary,
                                            fallbackBalance = liveBalance,
                                            onSelectAccount = { account ->
                                                accountsViewModel.openEdit(account.id)
                                                accounts()
                                            },
                                            onViewAllAccounts = accounts,
                                            onAddAccount = {
                                                accountsViewModel.openCreate(AccountType.BANK)
                                                accounts()
                                            },
                                        )
                                    },
                                    creditCardsDeck = {
                                        CreditCardsDeck(
                                            summary = dashboardAccountsSummary,
                                            onSelectCard = { card ->
                                                accountsViewModel.openEdit(card.id)
                                                accounts()
                                            },
                                            onAddCard = {
                                                accountsViewModel.openCreate(AccountType.CREDIT_CARD)
                                                accounts()
                                            },
                                        )
                                    },
                                    recentTransactions = {
                                        val owner = session?.owner
                                        if (owner != null) {
                                            val recentFeed = remember(owner) { ledgerViewModel.observeRecentPreview(owner) }
                                            val recentPage by recentFeed.collectAsStateWithLifecycle(initialValue = null)
                                            var categoryTarget by remember { mutableStateOf<Posting?>(null) }
                                            val localById = ledgerState.localChanges
                                                .filter { it.serverId != null }
                                                .associateBy { it.serverId }
                                            val previewPostings = recentPage?.items.orEmpty().map { item ->
                                                localById[item.id]?.posting ?: item
                                            }
                                            RecentTransactionsCard(
                                                postings = previewPostings,
                                                onViewAll = transactions,
                                                onSelectPosting = { posting ->
                                                    ledgerViewModel.openPostingFromSearch(posting)
                                                    transactions()
                                                },
                                                onSelectCategory = { posting ->
                                                    categoryTarget = posting
                                                },
                                                onAdd = onAdd,
                                            )
                                            categoryTarget?.let { target ->
                                                CategoryPickerSheet(
                                                    kind = target.kind,
                                                    selectedCategory = target.category,
                                                    onDismiss = { categoryTarget = null },
                                                    onSelect = { chosen ->
                                                        categoryTarget = null
                                                        ledgerViewModel.updateCategory(target, chosen.name)
                                                    },
                                                )
                                            }
                                        }
                                    },
                                    reviewPreview = { PendingReviewCountBadge(ledgerViewModel, session) },
                                )
                            },
                            insightsContent = { month, accounts, openBudgets, openCategory, back ->
                                InsightsRoute(month, planningViewModel, dashboardBreakdown, accounts, openBudgets, openCategory, back)
                            },
                            categoryTransactionsContent = { category, start, end, openTransactions, accounts, back ->
                                CategoryTransactionsRoute(
                                    category = category,
                                    start = start,
                                    end = end,
                                    session = session,
                                    ledgerViewModel = ledgerViewModel,
                                    onOpenPosting = { posting ->
                                        ledgerViewModel.openPostingFromSearch(posting)
                                        openTransactions()
                                    },
                                    onAccounts = accounts,
                                    onBack = back,
                                )
                            },
                            manualTransactionContent = { accounts, back ->
                                ManualTransactionRoute(ledgerViewModel, accounts, back)
                            },
                            searchContent = { accounts, pending, openTransactions, openPending, back ->
                                ImportSearchRoute(
                                    viewModel = importSearchViewModel,
                                    onAccounts = accounts,
                                    onPending = pending,
                                    onOpenPosting = { posting ->
                                        ledgerViewModel.openPostingFromSearch(posting)
                                        openTransactions()
                                    },
                                    onOpenCandidate = { candidate ->
                                        ledgerViewModel.openCandidateFromSearch(candidate)
                                        openPending()
                                    },
                                    onBack = back,
                                )
                            },
                            budgetsContent = { accounts, goals, onProfile ->
                                BudgetsRoute(planningViewModel, accounts, goals, onProfile)
                            },
                            goalsContent = { accounts, back, history ->
                                GoalsRoute(planningViewModel, accounts, back) { history(it.id, it.currency) }
                            },
                            historyContent = { id, currency, accounts, back ->
                                HistoryRoute(planningViewModel, id, currency, accounts, back)
                            },
                            recurringContent = { accounts, back -> RecurringRoute(planningViewModel, accounts, back) },
                            profileContent = { onAccounts, onGmail, onOpenTransactions ->
                                val smsAutoScanEnabled by smsPreferences.autoScanEnabled.collectAsStateWithLifecycle()
                                val smsPermissions = rememberSmsPermissionRequester(
                                    onPermissionGranted = {
                                        smsPreferences.setAutoScanEnabled(true)
                                        ledgerViewModel.importSms()
                                    },
                                    onDenied = ledgerViewModel::showSmsNotice,
                                )
                                LaunchedEffect(session) {
                                    if (session != null && gmailState.status == null && !gmailState.busy) {
                                        gmailViewModel.refresh()
                                    }
                                }
                                ProfilePreferences(
                                    model = accountsViewModel,
                                    appearance = appearance,
                                    onAppearance = { theme ->
                                        preferences.edit().putString("theme", theme.name).apply()
                                        appearance = theme
                                    },
                                    onAccounts = onAccounts,
                                    onGmail = onGmail,
                                    onRescanSms = smsPermissions::request,
                                    onToggleAutoScanSms = { enabled ->
                                        if (enabled) {
                                            if (smsPermissions.status.readSmsGranted) {
                                                smsPreferences.setAutoScanEnabled(true)
                                            } else {
                                                smsPermissions.request()
                                            }
                                        } else {
                                            smsPreferences.setAutoScanEnabled(false)
                                        }
                                    },
                                    onOpenTransactions = onOpenTransactions,
                                    gmailStatus = gmailState.status?.status,
                                    pendingSyncCount = ledgerState.localChanges.size,
                                    smsScanning = ledgerState.smsScanning,
                                    smsReadPermitted = smsPermissions.status.readSmsGranted,
                                    smsReceivePermitted = smsPermissions.status.receiveSmsGranted,
                                    smsAutoScanEnabled = smsAutoScanEnabled,
                                    smsLastSummary = ledgerState.smsLastSummary,
                                )
                            },
                            gmailContent = { accounts, back ->
                                GmailSyncRoute(gmailViewModel, accounts, back)
                            },
                            returnToDashboard = gmailState.navigateToDashboard,
                            onReturnedToDashboard = gmailViewModel::consumedDashboardNavigation,
                            hideNavigationBar = ledgerState.panel is LedgerPanel.Editor,
                            splitsContent = { transactionId, onAccounts, onBack, onOpenFriend, onOpenGroup, onProfile ->
                                SplitsRoute(
                                    splitsViewModel,
                                    onAccounts,
                                    transactionId,
                                    onBack = onBack?.let { close ->
                                        {
                                            accountsViewModel.refresh()
                                            close()
                                        }
                                    },
                                    onOpenFriend = onOpenFriend,
                                    onOpenGroup = onOpenGroup,
                                    onProfile = onProfile,
                                )
                            },
                            friendDetailContent = { friendId, onBack ->
                                FriendDetailRoute(splitsViewModel, friendId, onBack)
                            },
                            groupChatContent = { groupId, onBack, onOpenDetails ->
                                GroupChatRoute(splitsViewModel, groupId, onBack, onOpenDetails)
                            },
                            groupDetailsContent = { groupId, onBack, onDeleted ->
                                GroupDetailsRoute(splitsViewModel, groupId, onBack, onDeleted)
                            },
                        )
                    }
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
        val uri = incoming.data ?: return
        val base = incoming.dataString ?: return
        val extraFragment = incoming.getStringExtra(GMAIL_FRAGMENT_EXTRA)
        // Do not save the one-time opaque result in activity state or logs.
        incoming.data = null
        incoming.removeExtra(GMAIL_FRAGMENT_EXTRA)
        val rawFragment = uri.encodedFragment?.takeIf { it.isNotEmpty() } ?: extraFragment
        val callback = when {
            // Security note: only the short-lived, session-bound opaque proof crosses this handoff;
            // the backend requires the matching signed-in session to complete the OAuth flow.
            uri.scheme == "truespend" && uri.authority == "gmail" &&
                (uri.encodedPath.isNullOrEmpty() || uri.encodedPath == "/") &&
                uri.encodedQuery == null && !rawFragment.isNullOrEmpty() ->
                "https://${BuildConfig.GMAIL_LINK_HOST}/gmail#$rawFragment"
            !base.contains('#') && !extraFragment.isNullOrEmpty() -> "$base#$extraFragment"
            else -> base
        }
        gmailViewModel.acceptReturn(callback)
    }

    private companion object {
        const val GMAIL_FRAGMENT_EXTRA = "truespend_gmail_fragment"
    }
}
