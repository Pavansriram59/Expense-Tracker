package com.financetracker.presentation.transactions

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.financetracker.R
import com.financetracker.domain.transactions.Candidate
import com.financetracker.domain.transactions.CandidateMatch
import com.financetracker.domain.transactions.CategoryCatalog
import com.financetracker.domain.transactions.LedgerFilter
import com.financetracker.domain.transactions.LedgerKind
import com.financetracker.domain.transactions.PostingDraft
import com.financetracker.domain.transactions.formatTransactionDate
import com.financetracker.domain.transactions.formatTransactionDateTime
import com.financetracker.domain.transactions.replaceDateKeepingTime
import com.financetracker.presentation.components.ExpenseArrowIcon
import com.financetracker.presentation.components.FinanceAmount
import com.financetracker.presentation.components.FinanceBadge
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceDateField
import com.financetracker.presentation.components.FinanceSheet
import com.financetracker.presentation.components.IncomeArrowIcon
import com.financetracker.presentation.components.TransferArrowIcon
import com.financetracker.presentation.components.currencySymbol
import com.financetracker.presentation.components.formatCurrencyAmount
import com.financetracker.presentation.components.formatIsoDateForFilter
import com.financetracker.presentation.theme.financeColors

@Composable
internal fun LedgerEditor(state: LedgerState, panel: LedgerPanel.Editor, model: LedgerViewModel) {
    var draft by remember(panel) { mutableStateOf(panel.draft) }
    val preservedTimestamp = remember(panel) { panel.draft.date }
    var dateInput by remember(panel) { mutableStateOf(formatTransactionDate(panel.draft.date)) }
    var reject by remember(panel) { mutableStateOf(false) }
    var showCategoryPicker by remember(panel, draft.kind) { mutableStateOf(false) }
    val candidate = panel.candidate
    val enabled = !state.busy && (candidate == null ||
        (candidate.status == "PENDING" && candidate.observationKind == "payment"))
    val selection = state.accounts.filter {
        it.archivedAt == null && (panel.posting == null || it.currency == draft.currency) &&
            (draft.kind != LedgerKind.TRANSFER || it.type != com.financetracker.domain.accounts.AccountType.CREDIT_CARD)
    }
    LaunchedEffect(panel, candidate?.accountReference, selection) {
        val reference = candidate?.accountReference?.takeIf(String::isNotBlank) ?: return@LaunchedEffect
        if (draft.accountId.isBlank()) {
            val matched = selection.singleOrNull { it.currency == draft.currency && it.suffix == reference }
            if (matched != null) {
                draft = draft.copy(accountId = matched.id, currency = matched.currency)
            }
        }
    }
    val sources = when {
        candidate != null -> candidate.sources
        else -> panel.posting?.sources.orEmpty().ifEmpty { listOf("MANUAL") }
    }
    val sourceLabel = sources.joinToString(" · ") { src ->
        src.lowercase().replaceFirstChar(Char::uppercaseChar)
    }

    panel.reviewedServer?.let { server ->
        FinanceCard {
            Text("Current server transaction", style = MaterialTheme.typography.titleMedium)
            PostingSummary(state, server)
            Text(formatTransactionDateTime(server.date))
            server.method?.let { Text("Payment method: $it") }
            server.notes?.let { Text("Notes: $it") }
            Text("Review these details before applying your edited draft below.")
        }
    }

    // Option 3: Live preview banner mirroring a Transactions row
    EditorPreviewBanner(
        draft = draft,
        sourceLabel = sourceLabel,
        dateLabel = dateInput.ifBlank { formatTransactionDate(draft.date) },
        enabled = enabled,
        onCategoryClick = if (draft.kind != LedgerKind.TRANSFER) ({ showCategoryPicker = true }) else null,
    )

    if (candidate != null) {
        FinanceCard(highlighted = true) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FinanceAmount(
                    "Original amount",
                    formatCurrencyAmount(candidate.originalCurrency, candidate.originalAmount),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    style = MaterialTheme.typography.titleMedium,
                )
                FinanceBadge(candidate.status.lowercase().replaceFirstChar(Char::uppercaseChar))
            }
            if (candidate.draft.description.isNotBlank()) {
                Text(
                    candidate.draft.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        LedgerSelect("Type", draft.kind, enabled, listOf(LedgerKind.INCOME, LedgerKind.EXPENSE).map { it to it.label }) {
            draft = draft.copy(kind = it)
        }
    }

    // Option 3: 1-tap quick category strip + "All categories ›" opening CategoryPickerSheet
    if (draft.kind != LedgerKind.TRANSFER) {
        val quickCategories = CategoryCatalog.quickCategoriesFor(draft.kind)
        val resolvedId = CategoryCatalog.resolveCategory(draft.kind, draft.category)?.id
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.quick_category_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                TextButton(
                    onClick = { showCategoryPicker = true },
                    enabled = enabled,
                ) {
                    Text(stringResource(R.string.all_categories_action))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                quickCategories.forEach { category ->
                    val isSelected = category.id == resolvedId
                    val visual = categoryVisual(draft.kind, category.name)
                    FilterChip(
                        selected = isSelected,
                        enabled = enabled,
                        onClick = { draft = draft.copy(category = category.name) },
                        leadingIcon = {
                            Icon(
                                imageVector = visual.icon,
                                contentDescription = null,
                                tint = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else visual.tint,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = { Text(category.name, maxLines = 1) },
                        modifier = Modifier.semantics { selected = isSelected },
                    )
                }
            }
        }
    }

    // Compact grouped fields card with side-by-side Amount + Date
    FinanceCard {
        val fontScale = LocalDensity.current.fontScale
        val amountLabel = if (candidate == null) "Amount" else "Amount to post"
        val amountField: @Composable (Modifier) -> Unit = { fieldModifier ->
            OutlinedTextField(
                value = draft.amount,
                onValueChange = { draft = draft.copy(amount = it) },
                modifier = fieldModifier,
                enabled = enabled,
                label = { Text(amountLabel) },
                prefix = { Text(currencySymbol(draft.currency) + " ") },
                singleLine = true,
                shape = MaterialTheme.shapes.small,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
            )
        }
        val dateField: @Composable (Modifier) -> Unit = { fieldModifier ->
            FinanceDateField(
                value = dateInput,
                label = "Date",
                onDateSelected = { picked ->
                    val isoDate = picked.toString()
                    dateInput = isoDate
                    draft = draft.copy(date = replaceDateKeepingTime(isoDate, preservedTimestamp))
                },
                modifier = fieldModifier,
                enabled = enabled,
            )
        }

        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 280.dp && fontScale < 1.3f) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    amountField(Modifier.weight(1f))
                    dateField(Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    amountField(Modifier.fillMaxWidth())
                    dateField(Modifier.fillMaxWidth())
                }
            }
        }

        if (candidate != null && !candidate.hasObservedTimestamp && candidate.status == "PENDING") {
            Text(
                "Alert did not include a full timestamp; prefilled with import time. Adjust the date if needed.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        EditorAccountSelect(
            label = "Account",
            selected = draft.accountId,
            enabled = enabled,
            options = selection.map { it.id to it.name },
        ) { id ->
            val currency = selection.first { it.id == id }.currency
            draft = draft.copy(accountId = id, currency = currency, destinationId = "")
        }

        if (draft.kind == LedgerKind.TRANSFER) {
            val destinations = state.accounts.filter {
                it.archivedAt == null && it.id != draft.accountId && it.currency == draft.currency
            }
            EditorAccountSelect(
                label = "Destination",
                selected = draft.destinationId,
                enabled = enabled,
                options = destinations.map { it.id to it.name },
            ) {
                draft = draft.copy(destinationId = it)
            }
        }

        LedgerField(stringResource(R.string.edit_merchant_label), draft.description, enabled) {
            draft = draft.copy(description = it)
        }

        var moreDetails by remember(panel) { mutableStateOf(draft.method.isNotBlank() || draft.notes.isNotBlank()) }
        TextButton(onClick = { moreDetails = !moreDetails }) {
            Text(
                stringResource(
                    if (moreDetails) R.string.edit_method_notes_hide else R.string.edit_method_notes_show,
                ),
            )
        }
        if (moreDetails) {
            LedgerField("Payment method (optional)", draft.method, enabled) { draft = draft.copy(method = it) }
            LedgerField("Notes (optional)", draft.notes, enabled) { draft = draft.copy(notes = it) }
        }
    }

    if (candidate == null) {
        if (draft.kind == LedgerKind.EXPENSE && panel.posting == null) {
            Text(
                "Shared with friends? After the expense syncs, open it to set up a split.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = model::closePanel,
                enabled = !state.busy,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.cancel_action))
            }
            Button(
                onClick = { model.save(draft) },
                enabled = enabled,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.weight(2f),
            ) {
                Text(
                    when {
                        panel.reviewedServer != null -> "Apply reviewed draft"
                        panel.posting != null -> stringResource(R.string.save_changes_action)
                        else -> "Save transaction"
                    },
                )
            }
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

    if (showCategoryPicker) {
        CategoryPickerSheet(
            kind = draft.kind,
            selectedCategory = draft.category,
            onDismiss = { showCategoryPicker = false },
            onSelect = { chosen ->
                draft = draft.copy(category = chosen.name)
                showCategoryPicker = false
            },
        )
    }
}

@Composable
private fun EditorPreviewBanner(
    draft: PostingDraft,
    sourceLabel: String,
    dateLabel: String,
    enabled: Boolean,
    onCategoryClick: (() -> Unit)?,
) {
    val accent = when (draft.kind) {
        LedgerKind.INCOME -> financeColors.income
        LedgerKind.EXPENSE -> financeColors.expense
        LedgerKind.TRANSFER -> financeColors.settlement
    }
    val typeIcon = when (draft.kind) {
        LedgerKind.INCOME -> IncomeArrowIcon
        LedgerKind.EXPENSE -> ExpenseArrowIcon
        LedgerKind.TRANSFER -> TransferArrowIcon
    }
    val title = draft.description.takeIf(String::isNotBlank)
        ?: draft.category.takeIf(String::isNotBlank)
        ?: stringResource(R.string.transaction_fallback_title)
    val categoryPart = when {
        draft.kind == LedgerKind.TRANSFER -> LedgerKind.TRANSFER.label
        CategoryCatalog.isBlankOrUncategorized(draft.category) -> stringResource(R.string.category_uncategorized_label)
        else -> draft.category.trim()
    }
    val metaLine = listOf(categoryPart, sourceLabel, dateLabel).filter(String::isNotBlank).joinToString(" · ")
    val amountText = formatCurrencyAmount(draft.currency, draft.amount.ifBlank { "0.00" })

    FinanceCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CategoryGlyphBadge(
                kind = draft.kind,
                category = draft.category,
                labelForA11y = title,
                onClick = onCategoryClick,
                enabled = enabled,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (draft.kind != LedgerKind.TRANSFER && CategoryCatalog.isBlankOrUncategorized(draft.category)) {
                        financeColors.expense
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icon(
                    imageVector = typeIcon,
                    contentDescription = draft.kind.label,
                    tint = accent,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = amountText,
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    color = accent,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun EditorAccountSelect(
    label: String,
    selected: String,
    enabled: Boolean,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.first == selected }?.second ?: "Select"
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled && options.isNotEmpty(),
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$label: $current",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (choice, text) ->
                DropdownMenuItem(text = { Text(text) }, onClick = { expanded = false; onSelect(choice) })
            }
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
/** Bottom sheet displaying ledger filters, opened from the top-right Filter icon button. */
@Composable
internal fun LedgerFilterSheet(
    state: LedgerState,
    onDismiss: () -> Unit,
    onApply: (LedgerFilter) -> Unit,
) {
    var draft by remember(state.filter) { mutableStateOf(state.filter) }
    FinanceSheet("Transaction filters", onDismiss, "Apply filters", onSubmit = {
        onDismiss()
        onApply(draft)
    }) {
        if (draft != LedgerFilter()) {
            TextButton(onClick = { draft = LedgerFilter(); onDismiss(); onApply(LedgerFilter()) }, enabled = !state.busy) {
                Text(androidx.compose.ui.res.stringResource(com.financetracker.R.string.clear_filters))
            }
        }
        LedgerSelect("Account", draft.accountId, !state.busy, listOf("" to "All") + state.accounts.map { it.id to it.name }) {
            draft = draft.copy(accountId = it)
        }
        val kinds: List<Pair<LedgerKind?, String>> = listOf(null to "All") + LedgerKind.entries.map { it to it.label }
        LedgerSelect("Type", draft.kind, !state.busy, kinds) { draft = draft.copy(kind = it) }
        LedgerField("Category", draft.category, !state.busy) { draft = draft.copy(category = it) }
        FinanceDateField(
            value = draft.from,
            label = "From",
            onDateSelected = { picked -> draft = draft.copy(from = formatIsoDateForFilter(picked, endOfDay = false)) },
            onClear = { draft = draft.copy(from = "") },
            enabled = !state.busy,
        )
        FinanceDateField(
            value = draft.to,
            label = "To",
            onDateSelected = { picked -> draft = draft.copy(to = formatIsoDateForFilter(picked, endOfDay = true)) },
            onClear = { draft = draft.copy(to = "") },
            enabled = !state.busy,
        )
        LedgerField("Minimum amount", draft.minimum, !state.busy, KeyboardType.Decimal) { draft = draft.copy(minimum = it) }
        LedgerField("Maximum amount", draft.maximum, !state.busy, KeyboardType.Decimal) { draft = draft.copy(maximum = it) }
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
