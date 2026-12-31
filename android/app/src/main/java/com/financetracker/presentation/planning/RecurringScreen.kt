package com.financetracker.presentation.planning

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
import com.financetracker.presentation.components.FinanceOverflowMenu
import com.financetracker.presentation.components.FinanceSection
import com.financetracker.presentation.components.FinanceTextField
import com.financetracker.presentation.components.formatCurrencyAmount
import com.financetracker.presentation.screens.FinanceScreen
import com.financetracker.presentation.theme.financeColors
import com.financetracker.presentation.transactions.LedgerSelect
import com.financetracker.domain.transactions.IstZone
import com.financetracker.R
import java.time.LocalDate
import java.util.UUID

private val overview = PlanningQuery.Recurring

/** Show server-calculated expected dates and provide explicit payment confirmation. */
@Composable
internal fun RecurringRoute(model: PlanningViewModel, onAccounts: () -> Unit, onBack: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    var historyRule by remember { mutableStateOf<RecurringRule?>(null) }
    var offset by remember { mutableStateOf(0) }
    var payment by remember { mutableStateOf<RecurringPayment?>(null) }
    var editingSchedule by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<RecurringRule?>(null) }
    val query = payment?.let { PlanningQuery.RecurringMatches(it.id) }
        ?: historyRule?.let { PlanningQuery.RecurringHistory(it.id, offset) } ?: overview
    LaunchedEffect(query) { if (state.query != query || !state.loading) model.load(query) }
    val snapshot = state.snapshot.takeIf { state.query == query }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) model.load(overview)
    }
    val back = {
        if (query == overview) onBack() else { payment = null; historyRule = null }
    }
    BackHandler(query != overview, onBack = back)
    val recurringSnapshot = snapshot as? PlanningSnapshot.Recurring
    FinanceScreen(
        title = R.string.recurring_title,
        onBack = back,
        trailingAction = if (recurringSnapshot != null) ({
            FinanceOverflowMenu(
                listOf(
                    FinanceMenuAction("Refresh", enabled = !state.loading, onClick = { model.load(overview) }),
                    FinanceMenuAction(
                        label = "Create schedule",
                        enabled = recurringSnapshot.accounts.isNotEmpty(),
                        onClick = {
                            model.clearWriteFeedback()
                            editingRule = null
                            editingSchedule = true
                        },
                    ),
                ),
            )
        }) else null,
    ) {
        PlanningStatus(state, { model.load(query) }, onAccounts)
        when (snapshot) {
            is PlanningSnapshot.Recurring -> RecurringOverview(
                snapshot = snapshot,
                state = state,
                model = model,
                editing = editingSchedule,
                rule = editingRule,
                onEditRule = { target ->
                    model.clearWriteFeedback()
                    editingRule = target
                    editingSchedule = true
                },
                onCloseEditor = { editingSchedule = false },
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
    editing: Boolean,
    rule: RecurringRule?,
    onEditRule: (RecurringRule) -> Unit,
    onCloseEditor: () -> Unit,
    onHistory: (RecurringRule) -> Unit,
    onPay: (RecurringPayment) -> Unit,
    onPermission: () -> Unit,
) {
    var cancel by remember { mutableStateOf<RecurringRule?>(null) }
    var preferences by remember { mutableStateOf(false) }
    val workspace = snapshot.workspace
    if (snapshot.accounts.isEmpty()) Text("An active account is required. Add one from Accounts.")
    state.writeError?.let { if (!editing && cancel == null && !preferences) Text(it, color = MaterialTheme.colorScheme.error) }
    FinanceCard {
        Text("Bill reminders", style = MaterialTheme.typography.titleMedium)
        FlowRow {
            TextButton(onClick = { model.clearWriteFeedback(); preferences = true }) { Text("Preferences") }
            TextButton(onClick = onPermission) { Text("Allow local notifications") }
        }
        val reminders = workspace.upcoming.filter { it.reminderVisible }
        if (reminders.isEmpty()) Text(if (workspace.preferences.enabled) "No bill reminders." else "Bill reminders are off.")
        reminders.forEach { item ->
            Text("${item.name} · ${item.due}")
            TextButton(onClick = { model.change(PlanningChange.DismissReminder(item.id), overview) {} },
                enabled = !state.saving) { Text("Dismiss reminder") }
        }
    }
    FinanceSection("Expected payments")
    if (workspace.moreDue) Text("Refresh to process more of the schedule backlog.")
    if (workspace.upcoming.isEmpty()) PlanningEmpty("No expected payments")
    workspace.upcoming.forEach { item ->
        FinanceCard {
            PaymentSummary(item)
            TextButton(onClick = { model.clearWriteFeedback(); onPay(item) }) { Text("Confirm payment") }
        }
    }
    FinanceSection("Schedules")
    if (workspace.schedules.isEmpty()) PlanningEmpty("No recurring schedules")
    workspace.schedules.forEach { item ->
        ScheduleCard(item, state.saving, onHistory = { onHistory(item) },
            onEdit = { onEditRule(item) },
            onCancel = { model.clearWriteFeedback(); cancel = item },
            onState = { model.change(PlanningChange.RuleStatus(item.id, it, item.version), overview) {} })
    }
    if (editing) ScheduleEditor(rule, snapshot.accounts, state, onCloseEditor) { input ->
        model.change(PlanningChange.SaveRule(rule?.id, input), overview) { onCloseEditor() }
    }
    cancel?.let { row ->
        PlanningEditor("Cancel schedule?", state, { cancel = null }, onSave = {
            model.change(PlanningChange.RuleStatus(row.id, "CANCELLED", row.version), overview) { cancel = null }
        }, action = "Cancel schedule") { Text("Confirmed payments and history are retained.") }
    }
    if (preferences) ReminderEditor(workspace.preferences, state, { preferences = false }) { updated ->
        model.change(PlanningChange.SaveReminders(updated), overview) { preferences = false }
    }
}

@Composable
private fun ScheduleCard(
    rule: RecurringRule, busy: Boolean, onHistory: () -> Unit, onEdit: () -> Unit, onCancel: () -> Unit,
    onState: (String) -> Unit,
) {
    FinanceCard {
        Text(rule.name, style = MaterialTheme.typography.titleMedium)
        FinanceAmount(rule.frequency.lowercase().replaceFirstChar(Char::uppercaseChar),
            formatCurrencyAmount(rule.currency, rule.amount))
        FinanceBadge(rule.status.lowercase().replaceFirstChar(Char::uppercaseChar),
            if (rule.status == "ACTIVE") financeColors.income else financeColors.warning)
        rule.nextDue?.let { Text("Next due: $it") }
        FlowRow {
            TextButton(onClick = onHistory) { Text("History") }
            if (rule.status != "CANCELLED") {
                val active = rule.status == "ACTIVE"
                TextButton(onClick = onEdit, enabled = !busy) { Text("Edit") }
                TextButton(onClick = { onState(if (active) "PAUSED" else "ACTIVE") }, enabled = !busy) {
                    Text(if (active) "Pause" else "Resume")
                }
                TextButton(onClick = onCancel, enabled = !busy) { Text("Cancel schedule") }
            }
        }
    }
}

@Composable
private fun ScheduleEditor(
    row: RecurringRule?, accounts: List<RecurringOption>, state: PlanningState, close: () -> Unit,
    save: (RecurringRuleInput) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(row?.name.orEmpty()) }
    var account by rememberSaveable { mutableStateOf(row?.accountId ?: accounts.firstOrNull()?.id.orEmpty()) }
    var type by rememberSaveable { mutableStateOf(row?.type ?: "EXPENSE") }
    var amount by rememberSaveable { mutableStateOf(row?.amount.orEmpty()) }
    var frequency by rememberSaveable { mutableStateOf(row?.frequency ?: "MONTHLY") }
    var start by rememberSaveable { mutableStateOf(row?.start ?: LocalDate.now(IstZone).toString()) }
    var end by rememberSaveable { mutableStateOf(row?.end.orEmpty()) }
    var category by rememberSaveable { mutableStateOf(row?.category.orEmpty()) }
    var lead by rememberSaveable { mutableStateOf(row?.lead?.toString().orEmpty()) }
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
