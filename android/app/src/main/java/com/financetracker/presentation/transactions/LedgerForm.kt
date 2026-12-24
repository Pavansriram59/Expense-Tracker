package com.financetracker.presentation.transactions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import com.financetracker.domain.transactions.LedgerFilter
import com.financetracker.domain.transactions.LedgerKind
import com.financetracker.domain.transactions.Candidate
import com.financetracker.domain.transactions.CandidateMatch
import com.financetracker.domain.transactions.PostingDraft
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.theme.FinanceSpacing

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
        SourceBadges(candidate.sources)
        Text(candidate.status.lowercase().replaceFirstChar(Char::uppercaseChar))
        LedgerSelect("Type", draft.kind, enabled, listOf(LedgerKind.INCOME, LedgerKind.EXPENSE).map { it to it.label }) {
            draft = draft.copy(kind = it)
        }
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
    LedgerField("Amount", draft.amount, enabled) { draft = draft.copy(amount = it) }
    LedgerField("Date and time (UTC)", draft.date, enabled) { draft = draft.copy(date = it) }
    if (draft.kind != LedgerKind.TRANSFER) {
        LedgerField("Category (optional)", draft.category, enabled) { draft = draft.copy(category = it) }
    }
    LedgerField("Merchant or description (optional)", draft.description, enabled) { draft = draft.copy(description = it) }
    LedgerField("Payment method (optional)", draft.method, enabled) { draft = draft.copy(method = it) }
    LedgerField("Notes (optional)", draft.notes, enabled) { draft = draft.copy(notes = it) }
    if (candidate == null) {
        Button(onClick = { model.save(draft) }, enabled = enabled) {
            Text(if (panel.reviewedServer != null) "Apply reviewed draft" else "Save transaction")
        }
    } else if (candidate.status == "PENDING") {
        if (candidate.observationKind == "payment") {
            Button(onClick = { model.save(draft, confirm = true) }, enabled = enabled) { Text("Confirm and post") }
            if (draft.kind == LedgerKind.EXPENSE) {
                TextButton(onClick = { model.save(draft, confirm = true, shared = true) }, enabled = enabled) {
                    Text("Confirm shared expense")
                }
            }
            TextButton(onClick = { model.findMatches(candidate) }, enabled = enabled) { Text("Find possible matches") }
            TextButton(onClick = { model.save(draft) }, enabled = enabled) { Text("Save review without posting") }
        }
        TextButton(onClick = { reject = true }, enabled = !state.busy) { Text("Reject") }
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
            }) { Text("Link without posting") }
        },
        dismissButton = { TextButton(onClick = model::closeMatches) { Text("Close") } },
    )
}
@Composable
internal fun LedgerFilters(state: LedgerState, onApply: (LedgerFilter) -> Unit) {
    var filter by remember(state.filter) { mutableStateOf(state.filter) }
    var expanded by remember { mutableStateOf(false) }
    FinanceCard {
        LedgerField("Search merchant or notes", filter.query, !state.busy) { filter = filter.copy(query = it) }
        TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide filters" else "Filters") }
        if (expanded) {
            LedgerSelect("Account", filter.accountId, !state.busy, listOf("" to "All") + state.accounts.map { it.id to it.name }) {
                filter = filter.copy(accountId = it)
            }
            val kinds: List<Pair<LedgerKind?, String>> = listOf(null to "All") + LedgerKind.entries.map { it to it.label }
            LedgerSelect("Type", filter.kind, !state.busy, kinds) { filter = filter.copy(kind = it) }
            LedgerField("Category", filter.category, !state.busy) { filter = filter.copy(category = it) }
            LedgerField("From (UTC)", filter.from, !state.busy) { filter = filter.copy(from = it) }
            LedgerField("To (UTC)", filter.to, !state.busy) { filter = filter.copy(to = it) }
            LedgerField("Minimum amount", filter.minimum, !state.busy) { filter = filter.copy(minimum = it) }
            LedgerField("Maximum amount", filter.maximum, !state.busy) { filter = filter.copy(maximum = it) }
        }
        Row {
            Button(onClick = { onApply(filter) }, enabled = !state.busy) { Text("Apply") }
            TextButton(onClick = { filter = LedgerFilter(); onApply(filter) }, enabled = !state.busy) { Text("Clear") }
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
        TextButton(onClick = { expanded = true }, enabled = enabled && options.isNotEmpty()) { Text("$label: $current") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (choice, text) ->
                DropdownMenuItem(text = { Text(text) }, onClick = { expanded = false; onSelect(choice) })
            }
        }
    }
}

@Composable
private fun LedgerField(label: String, value: String, enabled: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), enabled = enabled, label = { Text(label) }, singleLine = true)
}

@Composable
internal fun SourceBadges(sources: List<String>) {
    Row(horizontalArrangement = Arrangement.spacedBy(FinanceSpacing.small)) {
        sources.forEach { source ->
            val label = when (source) { "SMS" -> "SMS"; "GMAIL" -> "Gmail"; else -> "Manual" }
            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(label, Modifier.padding(horizontal = FinanceSpacing.small), style = MaterialTheme.typography.labelMedium)
            }
        }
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
