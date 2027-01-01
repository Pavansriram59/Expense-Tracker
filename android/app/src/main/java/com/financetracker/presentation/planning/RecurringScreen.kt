package com.financetracker.presentation.planning

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.domain.planning.PlanningChange
import com.financetracker.domain.planning.PlanningQuery
import com.financetracker.domain.planning.PlanningSnapshot
import com.financetracker.domain.planning.RecurringOption
import com.financetracker.domain.planning.RecurringPayment
import com.financetracker.domain.planning.RecurringRule
import com.financetracker.domain.planning.RecurringRuleInput
import com.financetracker.domain.planning.ReminderPreferences
import com.financetracker.presentation.components.FinanceAmount
import com.financetracker.presentation.components.FinanceBadge
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceDateField
import com.financetracker.presentation.components.FinanceMenuAction
import com.financetracker.presentation.components.FinanceMessage
import com.financetracker.presentation.components.FinanceOverflowMenu
import com.financetracker.presentation.components.FinanceTextField
import com.financetracker.presentation.components.SlidersTuneIcon
import com.financetracker.presentation.components.formatCurrencyAmount
import com.financetracker.presentation.screens.FinanceScreen
import com.financetracker.presentation.theme.financeColors
import com.financetracker.presentation.transactions.LedgerSelect
import com.financetracker.domain.transactions.IstZone
import com.financetracker.R
import java.time.LocalDate
import java.util.UUID

private val overview = PlanningQuery.Recurring

private fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS,
    ) == PackageManager.PERMISSION_GRANTED

/** Show server-calculated expected dates and provide explicit payment confirmation. */
@Composable
internal fun RecurringRoute(model: PlanningViewModel, onAccounts: () -> Unit, onBack: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var notificationsGranted by remember { mutableStateOf(hasNotificationPermission(context)) }
    var historyRule by remember { mutableStateOf<RecurringRule?>(null) }
    var offset by remember { mutableStateOf(0) }
    var payment by remember { mutableStateOf<RecurringPayment?>(null) }
    var editingSchedule by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<RecurringRule?>(null) }
    var selectedTemplate by remember { mutableStateOf<RecurringTemplate?>(null) }
    var preferencesOpen by remember { mutableStateOf(false) }
    val query = payment?.let { PlanningQuery.RecurringMatches(it.id) }
        ?: historyRule?.let { PlanningQuery.RecurringHistory(it.id, offset) } ?: overview
    LaunchedEffect(query) { if (state.query != query || !state.loading) model.load(query) }
    val snapshot = state.snapshot.takeIf { state.query == query }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsGranted = granted || hasNotificationPermission(context)
        if (granted) model.load(overview)
    }
    val back = {
        if (query == overview) onBack() else { payment = null; historyRule = null }
    }
    BackHandler(query != overview, onBack = back)
    val recurringSnapshot = snapshot as? PlanningSnapshot.Recurring
    val isEmpty = recurringSnapshot?.workspace?.let { it.schedules.isEmpty() && it.upcoming.isEmpty() } == true
    val openCreateEditor: (RecurringTemplate?) -> Unit = { template ->
        model.clearWriteFeedback()
        editingRule = null
        selectedTemplate = template
        editingSchedule = true
    }
    val showFab = recurringSnapshot != null && !isEmpty && recurringSnapshot.accounts.isNotEmpty()
    FinanceScreen(
        title = R.string.recurring_title,
        onBack = back,
        floatingAction = if (showFab) ({
            ExtendedFloatingActionButton(
                onClick = { openCreateEditor(null) },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("New schedule") },
                shape = RoundedCornerShape(16.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        }) else null,
        trailingAction = if (recurringSnapshot != null) ({
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isEmpty) {
                    IconButton(onClick = { model.clearWriteFeedback(); preferencesOpen = true }) {
                        Icon(SlidersTuneIcon, contentDescription = "Reminder preferences")
                    }
                } else {
                    IconButton(onClick = { model.load(overview) }, enabled = !state.loading) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                }
                FinanceOverflowMenu(
                    listOf(
                        FinanceMenuAction("Refresh", enabled = !state.loading, onClick = { model.load(overview) }),
                        FinanceMenuAction(
                            label = "Create schedule",
                            enabled = recurringSnapshot.accounts.isNotEmpty(),
                            onClick = { openCreateEditor(null) },
                        ),
                    ),
                )
            }
        }) else null,
    ) {
        PlanningStatus(state, { model.load(query) }, onAccounts)
        when (snapshot) {
            is PlanningSnapshot.Recurring -> RecurringOverview(
                snapshot = snapshot,
                state = state,
                model = model,
                notificationsGranted = notificationsGranted,
                editing = editingSchedule,
                rule = editingRule,
                template = selectedTemplate,
                preferencesOpen = preferencesOpen,
                onOpenCreate = openCreateEditor,
                onEditRule = { target ->
                    model.clearWriteFeedback()
                    editingRule = target
                    selectedTemplate = null
                    editingSchedule = true
                },
                onCloseEditor = {
                    editingSchedule = false
                    selectedTemplate = null
                },
                onOpenPreferences = { model.clearWriteFeedback(); preferencesOpen = true },
                onClosePreferences = { preferencesOpen = false },
                onHistory = { historyRule = it; offset = 0 },
                onPay = { payment = it },
                onPermission = {
                    if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else model.load(overview)
                },
            )
            is PlanningSnapshot.RecurringHistory -> RecurringHistory(snapshot.items, offset) { offset = it }
            is PlanningSnapshot.RecurringMatches -> payment?.let { row ->
                PaymentEditor(row, snapshot.items, state, { payment = null }) { change ->
                    model.change(change, overview) { payment = null }
                }
            }
            else -> Unit
        }
    }
}

@Composable
private fun RecurringOverview(
    snapshot: PlanningSnapshot.Recurring,
    state: PlanningState,
    model: PlanningViewModel,
    notificationsGranted: Boolean,
    editing: Boolean,
    rule: RecurringRule?,
    template: RecurringTemplate?,
    preferencesOpen: Boolean,
    onOpenCreate: (RecurringTemplate?) -> Unit,
    onEditRule: (RecurringRule) -> Unit,
    onCloseEditor: () -> Unit,
    onOpenPreferences: () -> Unit,
    onClosePreferences: () -> Unit,
    onHistory: (RecurringRule) -> Unit,
    onPay: (RecurringPayment) -> Unit,
    onPermission: () -> Unit,
) {
    var cancel by remember { mutableStateOf<RecurringRule?>(null) }
    var actionRule by remember { mutableStateOf<RecurringRule?>(null) }
    val workspace = snapshot.workspace
    val isEmpty = workspace.schedules.isEmpty() && workspace.upcoming.isEmpty()
    val today = remember { LocalDate.now(IstZone) }
    val visibleWriteError = state.writeError.takeIf { !editing && cancel == null && !preferencesOpen }
    if (isEmpty) {
        RecurringEmptyOverview(
            hasAccounts = snapshot.accounts.isNotEmpty(),
            notificationsGranted = notificationsGranted,
            writeError = visibleWriteError,
            onCreateSchedule = { onOpenCreate(null) },
            onSelectTemplate = onOpenCreate,
            onOpenPreferences = onOpenPreferences,
            onRequestPermission = onPermission,
        )
    } else {
        val summary = remember(workspace.upcoming, workspace.schedules) {
            buildRecurringBentoSummary(workspace.upcoming, workspace.schedules)
        }
        val reminders = remember(workspace.upcoming) {
            workspace.upcoming.filter { it.reminderVisible }
        }
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (snapshot.accounts.isEmpty()) {
                FinanceMessage("An active account is required. Add one from Accounts.")
            }
            visibleWriteError?.let { FinanceMessage(it, error = true) }
            RecurringRemindersBanner(
                preferences = workspace.preferences,
                notificationsGranted = notificationsGranted,
                reminders = reminders,
                saving = state.saving,
                onOpenPreferences = onOpenPreferences,
                onRequestPermission = onPermission,
                onDismissReminder = { id ->
                    model.change(PlanningChange.DismissReminder(id), overview) {}
                },
            )
            RecurringBentoRow(summary = summary)
            RecurringSectionHeader(
                title = "Expected payments",
                badgeText = "${workspace.upcoming.size}",
            )
            if (workspace.moreDue) {
                FinanceMessage("Refresh to process more of the schedule backlog.")
            }
            if (workspace.upcoming.isEmpty()) {
                PlanningEmpty("No expected payments")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    workspace.upcoming.forEach { item ->
                        RecurringExpectedPaymentCard(
                            item = item,
                            today = today,
                            onConfirm = {
                                model.clearWriteFeedback()
                                onPay(item)
                            },
                        )
                    }
                }
            }
            RecurringSectionHeader(
                title = "Schedules",
                badgeText = "${workspace.schedules.size} total",
            )
            if (workspace.schedules.isEmpty()) {
                PlanningEmpty("No recurring schedules")
            } else {
                RecurringSchedulesGroupCard(
                    rules = workspace.schedules,
                    onSelectRule = { rule -> actionRule = rule },
                )
            }
        }
    }
    actionRule?.let { target ->
        val accountLabel = snapshot.accounts.firstOrNull { it.id == target.accountId }?.label ?: "Account"
        RecurringScheduleActionsSheet(
            rule = target,
            accountLabel = accountLabel,
            preferences = workspace.preferences,
            busy = state.saving,
            onDismiss = { actionRule = null },
            onHistory = {
                actionRule = null
                onHistory(target)
            },
            onEdit = {
                actionRule = null
                onEditRule(target)
            },
            onToggleStatus = { nextStatus ->
                actionRule = null
                model.change(PlanningChange.RuleStatus(target.id, nextStatus, target.version), overview) {}
            },
            onCancel = {
                actionRule = null
                model.clearWriteFeedback()
                cancel = target
            },
        )
    }
    if (editing) ScheduleEditor(rule, template, snapshot.accounts, state, onCloseEditor) { input ->
        model.change(PlanningChange.SaveRule(rule?.id, input), overview) { onCloseEditor() }
    }
    cancel?.let { row ->
        PlanningEditor("Cancel schedule?", state, { cancel = null }, onSave = {
            model.change(PlanningChange.RuleStatus(row.id, "CANCELLED", row.version), overview) { cancel = null }
        }, action = "Cancel schedule") { Text("Confirmed payments and history are retained.") }
    }
    if (preferencesOpen) ReminderEditor(workspace.preferences, state, onClosePreferences) { updated ->
        model.change(PlanningChange.SaveReminders(updated), overview) { onClosePreferences() }
    }
}

@Composable
private fun ScheduleEditor(
    row: RecurringRule?,
    template: RecurringTemplate?,
    accounts: List<RecurringOption>,
    state: PlanningState,
    close: () -> Unit,
    save: (RecurringRuleInput) -> Unit,
) {
    val defaults = remember(row?.id, template) { initialScheduleDefaults(template) }
    var name by rememberSaveable(row?.id, template?.id) { mutableStateOf(row?.name ?: defaults.name) }
    var account by rememberSaveable(row?.id, template?.id) {
        mutableStateOf(row?.accountId ?: accounts.firstOrNull()?.id.orEmpty())
    }
    var type by rememberSaveable(row?.id, template?.id) { mutableStateOf(row?.type ?: defaults.type) }
    var amount by rememberSaveable(row?.id, template?.id) { mutableStateOf(row?.amount.orEmpty()) }
    var frequency by rememberSaveable(row?.id, template?.id) { mutableStateOf(row?.frequency ?: defaults.frequency) }
    var start by rememberSaveable(row?.id, template?.id) {
        mutableStateOf(row?.start ?: LocalDate.now(IstZone).toString())
    }
    var end by rememberSaveable(row?.id, template?.id) { mutableStateOf(row?.end.orEmpty()) }
    var category by rememberSaveable(row?.id, template?.id) { mutableStateOf(row?.category ?: defaults.category) }
    var lead by rememberSaveable(row?.id, template?.id) { mutableStateOf(row?.lead?.toString().orEmpty()) }
    var validation by remember { mutableStateOf<String?>(null) }
    PlanningEditor(if (row == null) "Create recurring schedule" else "Edit schedule", state, close, onSave = {
        val days = lead.trim().toIntOrNull()
        if (lead.isNotBlank() && (days == null || days !in 0..30)) validation = "Enter 0–30 lead days or leave it blank."
        else {
            validation = null
            save(RecurringRuleInput(name.trim(), account, type, amount.trim(), frequency, start.trim(),
                end.trim().ifBlank { null }, category.trim().ifBlank { null }, days, row?.version))
        }
    }, validation = validation) {
        Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            FinanceTextField(name, { name = it }, "Name or merchant")
            LedgerSelect("Account", account, !state.saving, accounts.map { it.id to it.label }) { account = it }
            LedgerSelect("Type", type, !state.saving, listOf("INCOME" to "Income", "EXPENSE" to "Expense")) { type = it }
            LedgerSelect("Frequency", frequency, !state.saving, listOf("DAILY", "WEEKLY", "MONTHLY", "YEARLY")
                .map { it to it.lowercase() }) { frequency = it }
            FinanceTextField(amount, { amount = it }, "Expected amount")
            FinanceTextField(category, { category = it }, "Category (optional)")
            FinanceDateField(
                value = start,
                label = stringResource(R.string.recurring_start_label),
                onDateSelected = { start = it.toString() },
                enabled = !state.saving,
            )
            FinanceDateField(
                value = end,
                label = stringResource(R.string.recurring_end_label),
                onDateSelected = { end = it.toString() },
                onClear = { end = "" },
                enabled = !state.saving,
            )
            FinanceTextField(lead, { lead = it }, "Reminder lead days (optional)")
        }
    }
}

@Composable
private fun PaymentEditor(
    payment: RecurringPayment, matches: List<RecurringOption>, state: PlanningState, close: () -> Unit,
    save: (PlanningChange.ConfirmPayment) -> Unit,
) {
    var date by rememberSaveable { mutableStateOf(LocalDate.now(IstZone).toString()) }
    var existing by rememberSaveable { mutableStateOf("") }
    val keys = remember { mutableMapOf<Pair<String?, String?>, String>() }
    PlanningEditor("Confirm payment", state, close, onSave = {
        val actualDate = date.takeIf { existing.isBlank() }
        val posting = existing.ifBlank { null }
        val key = keys.getOrPut(actualDate to posting) { UUID.randomUUID().toString() }
        save(PlanningChange.ConfirmPayment(payment.id, key, actualDate, posting))
    }) {
        PaymentSummary(payment)
        Text("Record a real payment, or link an existing transaction.")
        LedgerSelect("Existing payment", existing, !state.saving, listOf("" to "Record a payment") +
            matches.map { it.id to it.label }) { existing = it }
        if (existing.isBlank()) {
            FinanceDateField(
                value = date,
                label = stringResource(R.string.recurring_actual_date_label),
                onDateSelected = { date = it.toString() },
                enabled = !state.saving,
            )
        }
    }
}

@Composable
private fun ReminderEditor(
    current: ReminderPreferences, state: PlanningState, close: () -> Unit, save: (ReminderPreferences) -> Unit,
) {
    var enabled by rememberSaveable { mutableStateOf(current.enabled) }
    var days by rememberSaveable { mutableStateOf(current.days.toString()) }
    var invalid by remember { mutableStateOf(false) }
    PlanningEditor("Bill reminder preferences", state, close, onSave = {
        val value = days.trim().toIntOrNull()
        invalid = value == null || value !in 0..30
        if (value != null && !invalid) save(ReminderPreferences(enabled, value))
    }, validation = if (invalid) "Enter 0–30 lead days." else null) {
        LedgerSelect("Reminders", enabled, !state.saving, listOf(true to "Enabled", false to "Disabled")) { enabled = it }
        FinanceTextField(days, { days = it }, "Default lead days")
    }
}

@Composable
private fun RecurringHistory(rows: List<RecurringPayment>, offset: Int, page: (Int) -> Unit) {
    Text("Payment history", style = MaterialTheme.typography.titleLarge)
    if (rows.isEmpty()) PlanningEmpty("No occurrences on this page")
    rows.forEach { item -> FinanceCard { PaymentSummary(item) } }
    FlowRow {
        TextButton(onClick = { page(offset - 100) }, enabled = offset > 0) { Text("Previous") }
        TextButton(onClick = { page(offset + 100) }, enabled = rows.size == 100) { Text("Next") }
    }
}

@Composable
private fun PaymentSummary(item: RecurringPayment) {
    Text(item.name, style = MaterialTheme.typography.titleMedium)
    FinanceAmount("Due ${item.due}", formatCurrencyAmount(item.currency, item.amount))
    FinanceBadge(item.status.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercaseChar),
        if (item.status == "CONFIRMED") financeColors.income else financeColors.warning)
    if (item.attempts > 0) Text("Confirmation attempts: ${item.attempts}")
    item.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}
