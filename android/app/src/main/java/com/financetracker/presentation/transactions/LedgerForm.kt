package com.financetracker.presentation.transactions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.financetracker.domain.transactions.Candidate
import com.financetracker.domain.transactions.CandidateMatch
import com.financetracker.domain.transactions.LedgerFilter
import com.financetracker.domain.transactions.LedgerKind
import com.financetracker.domain.transactions.PostingDraft
import com.financetracker.presentation.components.FinanceAmount
import com.financetracker.presentation.components.FinanceBadge
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceSheet

@Composable
internal fun LedgerEditor(state: LedgerState, panel: LedgerPanel.Editor, model: LedgerViewModel) {
    var draft by remember(panel) { mutableStateOf(panel.draft) }
    var reject by remember(panel) { mutableStateOf(false) }
    val candidate = panel.candidate
    val enabled = !state.busy && (candidate == null ||
        (candidate.status == "PENDING" && candidate.observationKind == "payment"))
    val selection = state.accounts.filter {
        it.archivedAt == null && (panel.posting == null || it.currency == draft.currency) &&
            (draft.kind != LedgerKind.TRANSFER || it.type != com.financetracker.domain.accounts.AccountType.CREDIT_CARD)
    }
    panel.reviewedServer?.let { server ->
        FinanceCard {
            Text("Current server transaction", style = MaterialTheme.typography.titleMedium)
            PostingSummary(state, server)
            Text(server.date)
            server.method?.let { Text("Payment method: $it") }
            server.notes?.let { Text("Notes: $it") }
            Text("Review these details before applying your edited draft below.")
        }
    }
    if (candidate != null) {
        FinanceCard(highlighted = true) {
            SourceBadges(candidate.sources)
            FinanceAmount("Original amount", "${candidate.originalCurrency} ${candidate.originalAmount}",
                color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.headlineMedium)
            Text(candidate.draft.description.ifBlank { "Imported transaction" })
            FinanceBadge(candidate.status.lowercase().replaceFirstChar(Char::uppercaseChar))
        }
        LedgerSelect("Type", draft.kind, enabled, listOf(LedgerKind.INCOME, LedgerKind.EXPENSE).map { it to it.label }) {
            draft = draft.copy(kind = it)
        }
    } else {
        SourceBadges(panel.posting?.sources.orEmpty().ifEmpty { listOf("MANUAL") })
    }
    LedgerSelect("Account", draft.accountId, enabled, selection.map { it.id to it.name }) { id ->
        val currency = selection.first { it.id == id }.currency
        draft = draft.copy(accountId = id, currency = currency, destinationId = "")
    }
    if (draft.kind == LedgerKind.TRANSFER) {
        val destinations = state.accounts.filter {
            it.archivedAt == null && it.id != draft.accountId && it.currency == draft.currency
        }
        LedgerSelect("Destination", draft.destinationId, enabled, destinations.map { it.id to it.name }) {
            draft = draft.copy(destinationId = it)
        }
    }
    Text("Currency: ${draft.currency}")
    LedgerField(if (candidate == null) "Amount" else "Amount to post", draft.amount, enabled,
        keyboardType = KeyboardType.Decimal) { draft = draft.copy(amount = it) }
    LedgerField("Date and time (UTC)", draft.date, enabled) { draft = draft.copy(date = it) }
    if (draft.kind != LedgerKind.TRANSFER) {
        LedgerField("Category (optional)", draft.category, enabled) { draft = draft.copy(category = it) }
    }
    LedgerField("Merchant or description (optional)", draft.description, enabled) { draft = draft.copy(description = it) }
    var moreDetails by remember(panel) { mutableStateOf(draft.method.isNotBlank() || draft.notes.isNotBlank()) }
    TextButton(onClick = { moreDetails = !moreDetails }) {
        Text(if (moreDetails) "Hide optional details" else "Add payment method or notes")
    }
    if (moreDetails) {
        LedgerField("Payment method (optional)", draft.method, enabled) { draft = draft.copy(method = it) }
        LedgerField("Notes (optional)", draft.notes, enabled) { draft = draft.copy(notes = it) }
    }
    if (candidate == null) {
        if (draft.kind == LedgerKind.EXPENSE && panel.posting == null) {
            Text("Shared with friends? After the expense syncs, open it to set up a split.",
                style = MaterialTheme.typography.bodyMedium)
        }
        Button(onClick = { model.save(draft) }, enabled = enabled) {
            Text(if (panel.reviewedServer != null) "Apply reviewed draft" else "Save transaction")
        }
    } else if (candidate.status == "PENDING") {
        if (candidate.observationKind == "payment") {
            ConfirmImportedPayment(draft.kind, enabled) { shared -> model.save(draft, confirm = true, shared = shared) }
        }
        var showActions by remember(candidate.id) { mutableStateOf(false) }
        TextButton(onClick = { showActions = !showActions }, enabled = !state.busy) {
            Text(if (showActions) "Hide review actions" else "Other review actions")
        }
        if (showActions) {
            if (candidate.observationKind == "payment") {
                TextButton(onClick = { model.findMatches(candidate) }, enabled = enabled) { Text("Find possible matches") }
                TextButton(onClick = { model.save(draft) }, enabled = enabled) { Text("Save review without posting") }
            }
            TextButton(onClick = { reject = true }, enabled = !state.busy) { Text("Reject") }
        }
        if (reject) LedgerConfirmation(
            "Reject candidate?", "Nothing will be posted to the ledger.", { reject = false },
            { reject = false; model.reject(candidate) },
        )
        state.candidateMatches?.let { matches ->
            CandidateMatchDialog(candidate, matches, draft, model)
        }
    }
}

@Composable
internal fun ConfirmImportedPayment(kind: LedgerKind, enabled: Boolean, onConfirm: (Boolean) -> Unit) {
    var shared by remember(kind) { mutableStateOf<Boolean?>(null) }
    FinanceCard {
        val expense = kind == LedgerKind.EXPENSE
        if (expense) {
            Text("Was this expense shared with friends?", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = shared == false, enabled = enabled, onClick = { shared = false },
                    label = { Text("No, just me") })
                FilterChip(selected = shared == true, enabled = enabled, onClick = { shared = true },
                    label = { Text("Yes, split it") })
            }
            Text(
                if (shared == true) "Confirm the full payment, then allocate it. Only your share counts as spending after you save the split. Friends’ shares stay separate as money owed to you."
                else "If you paid only for yourself, the full amount counts as your spending.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Button(onClick = { onConfirm(shared == true) }, enabled = enabled && (!expense || shared != null),
            modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small) {
            Text(if (expense && shared == true) "Confirm and set up split" else "Confirm and post")
        }
    }
}

@Composable
private fun CandidateMatchDialog(
    candidate: Candidate, matches: List<CandidateMatch>, draft: PostingDraft, model: LedgerViewModel,
) {
    var selected by remember(matches) { mutableStateOf<CandidateMatch?>(null) }
    AlertDialog(
        onDismissRequest = model::closeMatches,
        title = { Text("Possible duplicates") },
        text = {
            Column {
                if (matches.isEmpty()) Text("No duplicates or ambiguous recurring payments were found.")
                else {
                    Text("Link only if both observations describe the same payment.")
                    LedgerSelect("Observation", selected, true, matches.map {
                        it to listOfNotNull(it.source, it.merchant, it.timestamp,
                            if (it.transactionId != null) "Posted" else "Pending").joinToString(" · ")
                    }) { selected = it }
                    selected?.let { match -> Text(match.reasons.joinToString(", ") { it.lowercase().replace('_', ' ') }) }
                    TextButton(onClick = { model.closeMatches(); model.save(draft, confirm = true, separate = true) }) {
                        Text("Confirm as separate payment")
                    }
                    if (draft.kind == LedgerKind.EXPENSE) {
                        TextButton(onClick = {
                            model.closeMatches()
                            model.save(draft, confirm = true, shared = true, separate = true)
                        }) { Text("Confirm separately and split") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = selected != null, onClick = {
                selected?.let {
                    model.closeMatches()
                    if (it.transactionId == null && it.occurrenceId != null) {
                        model.save(draft, confirm = true, occurrence = it.occurrenceId)
                    } else model.link(candidate, it)
                }
            }) {
                Text(if (selected?.occurrenceId != null && selected?.transactionId == null)
                    "Confirm scheduled payment" else "Link without posting")
            }
        },
        dismissButton = { TextButton(onClick = model::closeMatches) { Text("Close") } },
    )
}
@Composable
internal fun LedgerFilters(state: LedgerState, onApply: (LedgerFilter) -> Unit) {
    var filter by remember(state.filter) { mutableStateOf(state.filter) }
    val keyboard = LocalSoftwareKeyboardController.current
    var expanded by remember { mutableStateOf(false) }
    FinanceCard {
        OutlinedTextField(
            value = filter.query, onValueChange = { filter = filter.copy(query = it) },
            modifier = Modifier.fillMaxWidth(), label = { Text("Search merchant or notes") },
            leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, enabled = !state.busy,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); onApply(filter) }),
            shape = MaterialTheme.shapes.small,
        )
        FlowRow {
            TextButton(onClick = { keyboard?.hide(); onApply(filter) }, enabled = !state.busy) { Text("Search") }
            OutlinedButton(onClick = { expanded = true }, enabled = !state.busy) { Text("Filters") }
            if (filter != LedgerFilter()) TextButton(onClick = { filter = LedgerFilter(); onApply(filter) },
                enabled = !state.busy) { Text("Clear") }
        }
    }
    if (expanded) {
        var draft by remember { mutableStateOf(filter) }
        FinanceSheet("Transaction filters", { expanded = false }, "Apply filters", onSubmit = {
            filter = draft
            expanded = false
            onApply(draft)
        }) {
            LedgerSelect("Account", draft.accountId, !state.busy, listOf("" to "All") + state.accounts.map { it.id to it.name }) {
                draft = draft.copy(accountId = it)
            }
            val kinds: List<Pair<LedgerKind?, String>> = listOf(null to "All") + LedgerKind.entries.map { it to it.label }
            LedgerSelect("Type", draft.kind, !state.busy, kinds) { draft = draft.copy(kind = it) }
            LedgerField("Category", draft.category, !state.busy) { draft = draft.copy(category = it) }
            LedgerField("From (UTC)", draft.from, !state.busy) { draft = draft.copy(from = it) }
            LedgerField("To (UTC)", draft.to, !state.busy) { draft = draft.copy(to = it) }
            LedgerField("Minimum amount", draft.minimum, !state.busy, KeyboardType.Decimal) { draft = draft.copy(minimum = it) }
            LedgerField("Maximum amount", draft.maximum, !state.busy, KeyboardType.Decimal) { draft = draft.copy(maximum = it) }
        }
    }
}

@Composable
internal fun <T> LedgerSelect(
    label: String, selected: T, enabled: Boolean, options: List<Pair<T, String>>, onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        val current = options.firstOrNull { it.first == selected }?.second ?: "Select"
        OutlinedButton(onClick = { expanded = true }, enabled = enabled && options.isNotEmpty(),
            shape = MaterialTheme.shapes.small) { Text("$label: $current") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (choice, text) ->
                DropdownMenuItem(text = { Text(text) }, onClick = { expanded = false; onSelect(choice) })
            }
        }
    }
}

@Composable
private fun LedgerField(
    label: String, value: String, enabled: Boolean, keyboardType: KeyboardType = KeyboardType.Text,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), enabled = enabled, label = { Text(label) },
        singleLine = true, shape = MaterialTheme.shapes.small,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType))
}

@Composable
internal fun SourceBadges(sources: List<String>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        sources.map { source ->
            when (source.uppercase(java.util.Locale.ROOT)) {
                "SMS" -> "SMS"
                "GMAIL" -> "Gmail"
                "MANUAL" -> "Manual"
                "RECURRING" -> "Recurring"
                else -> "Source unavailable"
            }
        }.distinct().forEach { FinanceBadge(it) }
    }
}

@Composable
internal fun LedgerConfirmation(title: String, message: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Confirm") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
