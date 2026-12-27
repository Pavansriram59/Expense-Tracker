package com.financetracker.presentation.ingestion

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.data.ingestion.GmailBatch
import com.financetracker.presentation.components.FinanceBadge
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceLoadingState
import com.financetracker.presentation.components.FinanceMessage
import com.financetracker.presentation.components.FinanceSection
import com.financetracker.presentation.screens.FinanceScreen
import com.financetracker.presentation.theme.financeColors
import com.financetracker.presentation.transactions.LedgerConfirmation
import com.financetracker.R

/** Renders the existing Gmail destination with the backend's connection and import state. */
@Composable
internal fun GmailSyncRoute(
    model: GmailSyncViewModel, onPending: () -> Unit, onAccounts: () -> Unit, onSync: () -> Unit, onBack: () -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var browserUnavailable by remember { mutableStateOf(false) }
    LaunchedEffect(state.signedIn) { if (state.signedIn) model.refresh() }
    LaunchedEffect(state.browser) {
        state.browser?.let { address ->
            browserUnavailable = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address))) }.isFailure
            model.consumedBrowser()
        }
    }
    FinanceScreen(R.string.gmail_connection, onBack) {
        if (browserUnavailable) FinanceMessage("No browser could open Google authorization.", error = true)
        state.message?.let { FinanceMessage(it) }
        if (state.busy) FinanceLoadingState("Working…")
        if (state.signedIn) GmailConnectionCard(state, model, onPending)
        else TextButton(onClick = onAccounts) { Text("Sign in to manage Gmail") }
        TextButton(onClick = onSync) { Text("Synchronization status") }
    }
}

@Composable
private fun GmailConnectionCard(state: GmailSyncState, model: GmailSyncViewModel, onPending: () -> Unit) {
    val status = state.status?.status
    var confirmDisconnect by remember { mutableStateOf(false) }
    FinanceCard {
        FinanceBadge(when (status) {
            "connected" -> "Connected"
            "disconnected" -> "Not connected"
            "reauthorization_required" -> "Reconnect required"
            "revocation_pending" -> "Revocation pending"
            else -> "Connection status unavailable"
        }, if (status == "connected") financeColors.income else MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Last successful sync: ${state.status?.lastSuccess ?: "Never"}")
        TextButton(model::refresh, enabled = !state.busy) { Text("Refresh status") }
        if (status == "disconnected" || status == "reauthorization_required") {
            TextButton(model::openConsent, enabled = !state.busy) {
                Text(if (status == "disconnected") "Connect Gmail" else "Reconnect Gmail")
            }
        }
        if (status != null && status != "disconnected") {
            TextButton({ confirmDisconnect = true }, enabled = !state.busy) {
                Text(if (status == "revocation_pending") "Retry revocation" else "Disconnect Gmail")
            }
        }
    }
    if (confirmDisconnect) LedgerConfirmation(
        "Disconnect Gmail?", "Mailbox access stops. Existing transactions stay in your ledger.",
        { confirmDisconnect = false }, { confirmDisconnect = false; model.disconnect() },
    )
    FinanceSection("Import transactions")
    val canSync = !state.busy && status == "connected"
    FlowRow {
        TextButton({ model.start("incremental") }, enabled = canSync && state.retry == null) { Text("Sync new messages") }
        TextButton({ model.start("historical") }, enabled = canSync && state.retry == null) { Text("Import last seven days") }
        if (state.retry != null) TextButton(model::retry, enabled = canSync) { Text("Retry import") }
        TextButton(onPending) { Text("Review pending transactions") }
    }
    val batches = (listOfNotNull(state.progress) + state.recent).distinctBy { it.id }
    batches.forEach { batch ->
        GmailBatchCard(batch, !state.busy && status == "connected") { model.resume(batch) }
    }
}

@Composable
private fun GmailBatchCard(batch: GmailBatch, canSync: Boolean, onResume: () -> Unit) {
    FinanceCard {
        Text(when (batch.stage) {
            "bootstrap" -> "Initial mailbox scan"
            "recovery" -> "Recovery scan"
            "history" -> "New messages"
            else -> "Historical import · ${batch.from} to ${batch.to}"
        })
        Text(batch.status.replace('_', ' ').replaceFirstChar(Char::uppercaseChar))
        Text("${batch.pages} pages read · ${batch.staged} new · ${batch.duplicates} duplicates · " +
            "${batch.skipped} skipped · ${batch.failed} failed")
        if (batch.coverageGap) Text("Gmail history expired. The recovery scan covers only seven days.")
        batch.errorCode?.let { Text(gmailError(it)) }
        batch.retryAt?.let { Text("Retry after $it") }
        if (batch.status in setOf("running", "retry_wait", "reauthorization_required", "failed")) {
            TextButton(onResume, enabled = canSync) { Text(if (batch.status == "failed") "Restart import" else "Resume import") }
        }
    }
}
