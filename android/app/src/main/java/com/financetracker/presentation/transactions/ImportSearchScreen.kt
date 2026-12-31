package com.financetracker.presentation.transactions

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.R
import com.financetracker.domain.accounts.formatMinorUnits
import com.financetracker.domain.transactions.Candidate
import com.financetracker.domain.transactions.ImportSearchFilter
import com.financetracker.domain.transactions.ImportSearchResult
import com.financetracker.domain.transactions.LedgerKind
import com.financetracker.domain.transactions.LocalSmsObservation
import com.financetracker.domain.transactions.Posting
import com.financetracker.domain.transactions.formatTransactionDate
import com.financetracker.domain.transactions.formatTransactionDateTime
import com.financetracker.presentation.components.FinanceBadge
import com.financetracker.presentation.components.FinanceButton
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceEmptyState
import com.financetracker.presentation.components.FinanceLoadingState
import com.financetracker.presentation.components.FinanceMessage
import com.financetracker.presentation.components.FinancePage
import com.financetracker.presentation.components.formatCurrencyAmount
import com.financetracker.presentation.theme.FinanceSpacing
import com.financetracker.presentation.theme.FinanceTheme
import com.financetracker.presentation.theme.financeColors
import java.util.Locale

/** Route wrapper that refreshes encrypted local search cache whenever entered. */
@Composable
internal fun ImportSearchRoute(
    viewModel: ImportSearchViewModel,
    onAccounts: () -> Unit,
    onPending: () -> Unit,
    onOpenPosting: (Posting) -> Unit,
    onOpenCandidate: (Candidate) -> Unit,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.signedIn) {
        if (state.signedIn) viewModel.refresh()
    }
    ImportSearchScreen(
        state = state,
        onQueryChange = viewModel::updateQuery,
        onFilterSelect = viewModel::selectFilter,
        onRefresh = viewModel::refresh,
        onAccounts = onAccounts,
        onPending = onPending,
        onOpenPosting = onOpenPosting,
        onOpenCandidate = onOpenCandidate,
        onBack = onBack,
    )
}

@Composable
internal fun ImportSearchScreen(
    state: ImportSearchState,
    onQueryChange: (String) -> Unit,
    onFilterSelect: (ImportSearchFilter) -> Unit,
    onRefresh: () -> Unit,
    onAccounts: () -> Unit,
    onPending: () -> Unit,
    onOpenPosting: (Posting) -> Unit,
    onOpenCandidate: (Candidate) -> Unit,
    onBack: () -> Unit,
) {
    FinancePage(
        title = stringResource(R.string.search_imports_title),
        onBack = onBack,
        trailingAction = if (state.signedIn) ({
            IconButton(onClick = onRefresh, enabled = !state.loading) {
                Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.search_imports_refresh))
            }
        }) else null,
    ) {
        if (!state.signedIn) {
            FinanceEmptyState(
                stringResource(R.string.search_imports_sign_in_title),
                stringResource(R.string.search_imports_sign_in_message),
            )
            FinanceButton(stringResource(R.string.accounts), onAccounts)
            return@FinancePage
        }

        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            placeholder = { Text(stringResource(R.string.search_imports_placeholder)) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = if (state.query.isNotEmpty()) ({
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.search_imports_clear))
                }
            }) else null,
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )

        Text(
            stringResource(R.string.search_imports_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(FinanceSpacing.small),
        ) {
            FilterChip(
                selected = state.filter == ImportSearchFilter.ALL,
                onClick = { onFilterSelect(ImportSearchFilter.ALL) },
                label = { Text(stringResource(R.string.search_filter_all)) },
            )
            FilterChip(
                selected = state.filter == ImportSearchFilter.IMPORTED,
                onClick = { onFilterSelect(ImportSearchFilter.IMPORTED) },
                label = { Text(stringResource(R.string.search_filter_imported)) },
            )
            FilterChip(
                selected = state.filter == ImportSearchFilter.PENDING,
                onClick = { onFilterSelect(ImportSearchFilter.PENDING) },
                label = { Text(stringResource(R.string.search_filter_pending)) },
            )
            FilterChip(
                selected = state.filter == ImportSearchFilter.SMS,
                onClick = { onFilterSelect(ImportSearchFilter.SMS) },
                label = { Text(stringResource(R.string.search_filter_sms)) },
            )
        }

        state.error?.let { FinanceMessage(it, error = true) }
        if (state.loading && !state.loaded) {
            FinanceLoadingState(stringResource(R.string.planning_loading))
        }

        if (state.loaded && state.snapshot.isEmpty) {
            FinanceEmptyState(
                stringResource(R.string.search_imports_no_cache_title),
                stringResource(R.string.search_imports_no_cache_message),
            )
            TextButton(onClick = onPending) {
                Text(stringResource(R.string.search_open_pending))
            }
            return@FinancePage
        }

        if (state.loaded && state.results.isEmpty()) {
            FinanceEmptyState(
                stringResource(R.string.search_imports_empty_title),
                stringResource(R.string.search_imports_empty_message),
            )
            return@FinancePage
        }

        Column(verticalArrangement = Arrangement.spacedBy(FinanceSpacing.small)) {
            state.results.forEach { result ->
                when (result) {
                    is ImportSearchResult.TransactionMatch -> PostingSearchCard(result.posting) {
                        onOpenPosting(result.posting)
                    }
                    is ImportSearchResult.CandidateMatchRow -> CandidateSearchCard(result.candidate) {
                        onOpenCandidate(result.candidate)
                    }
                    is ImportSearchResult.SmsMatch -> SmsObservationSearchCard(result.observation, onPending)
                }
            }
        }
    }
}

@Composable
private fun PostingSearchCard(posting: Posting, onClick: () -> Unit) {
    val amountColor = when (posting.kind) {
        LedgerKind.INCOME -> financeColors.income
        LedgerKind.EXPENSE -> financeColors.expense
        LedgerKind.TRANSFER -> MaterialTheme.colorScheme.onSurface
    }
    FinanceCard(onClick = onClick) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                posting.description?.takeIf(String::isNotBlank) ?: posting.category ?: "Imported transaction",
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                formatCurrencyAmount(posting.currency, formatMinorUnits(posting.amountMinor)),
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                color = amountColor,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            posting.sources.forEach { source ->
                FinanceBadge(sourceLabel(source))
            }
            posting.category?.takeIf(String::isNotBlank)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(
            formatTransactionDateTime(posting.date),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CandidateSearchCard(candidate: Candidate, onClick: () -> Unit) {
    FinanceCard(onClick = onClick) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                candidate.draft.description.ifBlank { "Imported payment" },
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                formatCurrencyAmount(candidate.originalCurrency, candidate.originalAmount),
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            candidate.sources.forEach { source ->
                FinanceBadge(sourceLabel(source))
            }
            FinanceBadge(
                candidate.status.lowercase(Locale.ROOT).replaceFirstChar(Char::uppercaseChar),
                if (candidate.status == "PENDING") financeColors.warning else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        candidate.draft.date.takeIf(String::isNotBlank)?.let {
            Text(
                formatTransactionDateTime(it),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SmsObservationSearchCard(observation: LocalSmsObservation, onPending: () -> Unit) {
    FinanceCard(onClick = onPending) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                observation.merchant?.takeIf(String::isNotBlank) ?: stringResource(R.string.search_local_sms_title),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                formatCurrencyAmount(observation.currency, observation.amount),
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FinanceBadge(
                stringResource(
                    if (observation.submitted) R.string.search_local_sms_submitted else R.string.search_local_sms_staged,
                ),
                if (observation.submitted) MaterialTheme.colorScheme.onSecondaryContainer else financeColors.warning,
            )
            observation.accountReference?.takeIf(String::isNotBlank)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val metadata = listOfNotNull(
            observation.timestamp?.let(::formatTransactionDate),
            observation.externalReference?.takeIf(String::isNotBlank),
        ).joinToString(" · ")
        if (metadata.isNotEmpty()) {
            Text(metadata, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun sourceLabel(source: String): String = when (source.uppercase(Locale.ROOT)) {
    "SMS" -> "SMS"
    "EMAIL", "GMAIL" -> "Gmail"
    "MANUAL" -> "Manual"
    else -> source.lowercase(Locale.ROOT).replaceFirstChar(Char::uppercaseChar)
}

@Preview(name = "Search imports light", widthDp = 360, heightDp = 680)
@Preview(name = "Search imports dark", widthDp = 360, heightDp = 680, uiMode = 0x20)
@Composable
private fun ImportSearchPreview() {
    FinanceTheme {
        ImportSearchScreen(
            state = ImportSearchState(
                signedIn = true,
                query = "coffee",
                loaded = true,
                results = listOf(
                    ImportSearchResult.SmsMatch(
                        LocalSmsObservation(
                            id = "sms-1",
                            merchant = "Corner Coffee",
                            amount = "240.00",
                            currency = "INR",
                            direction = "debit",
                            kind = "payment",
                            timestamp = "2026-12-28T09:15:00Z",
                            accountReference = "XX1234",
                            externalReference = "UPI123456",
                            submitted = false,
                        ),
                    ),
                ),
            ),
            onQueryChange = {},
            onFilterSelect = {},
            onRefresh = {},
            onAccounts = {},
            onPending = {},
            onOpenPosting = {},
            onOpenCandidate = {},
            onBack = {},
        )
    }
}
