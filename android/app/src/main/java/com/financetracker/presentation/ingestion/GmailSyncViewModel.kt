package com.financetracker.presentation.ingestion

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financetracker.BuildConfig
import com.financetracker.data.ingestion.GmailBatch
import com.financetracker.data.ingestion.GmailCompletion
import com.financetracker.data.ingestion.GmailStatus
import com.financetracker.data.ingestion.GmailSyncRepository
import com.financetracker.data.ingestion.GmailSyncRequest
import com.financetracker.data.transactions.ledgerCode
import com.financetracker.domain.accounts.AccountRepository
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.accounts.SessionExpired
import com.financetracker.domain.transactions.LedgerFilter
import com.financetracker.domain.transactions.LedgerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import retrofit2.HttpException

internal data class GmailSyncState(
    val signedIn: Boolean = false,
    val busy: Boolean = false,
    val status: GmailStatus? = null,
    val recent: List<GmailBatch> = emptyList(),
    val progress: GmailBatch? = null,
    val retry: GmailSyncRequest? = null,
    val browser: String? = null,
    val message: String? = null,
    val navigateToDashboard: Boolean = false,
)

/** Presents backend-owned Gmail jobs without reading the mailbox or mutating the posting outbox. */
@HiltViewModel
internal class GmailSyncViewModel @Inject constructor(
    private val repository: GmailSyncRepository,
    private val ledger: LedgerRepository,
    private val accounts: AccountRepository,
    private val saved: SavedStateHandle,
) : ViewModel() {
    private val mutable = MutableStateFlow(GmailSyncState())
    val state = mutable.asStateFlow()
    private var session: AccountSession? = null
    private var work: Job? = null
    private var returned: GmailReturn? = null
    private var expire: (AccountSession) -> Unit = {}

    fun bind(active: AccountSession?, onExpiry: (AccountSession) -> Unit) {
        expire = onExpiry
        if (active === session) return
        work?.cancel()
        session = active
        mutable.value = GmailSyncState(signedIn = active != null)
        if (active != null) completeReturn()
    }

    fun acceptReturn(value: String) {
        returned = parseGmailReturn(value, BuildConfig.GMAIL_LINK_HOST) ?: return
        completeReturn()
    }

    fun refresh() = run { reload(it) }

    fun openConsent() = run { active ->
        val flow = repository.authorize(active)
        val url = checkNotNull(gmailConsentUrl(flow.url))
        saved["gmail-flow"] = flow.flowId
        saved["gmail-owner"] = active.owner
        saved["gmail-expiry"] = flow.expires
        mutable.update { it.copy(browser = url.toASCIIString()) }
    }

    fun consumedBrowser() { mutable.update { it.copy(browser = null) } }

    fun consumedDashboardNavigation() { mutable.update { it.copy(navigateToDashboard = false) } }

    fun disconnect() = run { active ->
        repository.disconnect(active)
        reload(active)
    }

    fun start(mode: String) = sync(GmailSyncRequest(UUID.randomUUID().toString(), mode))

    /** Starts a bounded historical import; [toInclusive] is converted to exclusive `date_to`. */
    fun startHistoricalRange(from: LocalDate, toInclusive: LocalDate) =
        sync(buildHistoricalSyncRequest(UUID.randomUUID().toString(), from, toInclusive))

    fun resume(batch: GmailBatch) = sync(
        if (batch.status == "failed") {
            GmailSyncRequest(
                UUID.randomUUID().toString(), batch.mode,
                batch.from.takeIf { batch.mode == "historical" }, batch.to.takeIf { batch.mode == "historical" },
            )
        } else GmailSyncRequest(batch.id),
    )

    fun retry() { state.value.retry?.let(::sync) }

    private fun sync(request: GmailSyncRequest) = run { active ->
        mutable.update { it.copy(retry = request) }
        val result = advanceGmail(request, { repository.sync(active, it) }) { batch ->
            mutable.update { it.copy(progress = batch, retry = GmailSyncRequest(batch.id)) }
        }
        mutable.update { it.copy(retry = null) }
        if (result.status.startsWith("completed")) {
            mutable.update { it.copy(message = "Import finished. Review the pending transactions.") }
        }
        if (result.staged > 0 || result.status.startsWith("completed")) refreshLedger(active)
        reload(active)
    }

    private suspend fun refreshLedger(active: AccountSession) {
        try {
            accounts.refresh(active)
            ledger.refreshCandidates(active, "PENDING", 1)
            ledger.refreshPostings(active, LedgerFilter(), 1)
        } catch (expired: SessionExpired) {
            throw expired
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            mutable.update { it.copy(message = "Import progress was saved. Refresh Transactions to load current records.") }
        }
    }

    private suspend fun reload(active: AccountSession) {
        val status = repository.status(active)
        mutable.update { it.copy(status = status) }
        val recent = repository.recent(active)
        mutable.update { state ->
            state.copy(recent = recent, progress = recent.firstOrNull { it.id == state.progress?.id } ?: state.progress)
        }
    }

    private fun completeReturn() {
        val active = session ?: return
        val callback = returned ?: return
        returned = null
        if (!gmailFlowIsCurrent(saved["gmail-flow"], saved["gmail-owner"], saved["gmail-expiry"], callback.flowId, active.owner)) {
            mutable.update { it.copy(message = "This Gmail authorization attempt has expired or does not match.") }
            return
        }
        saved.remove<String>("gmail-flow")
        saved.remove<String>("gmail-owner")
        saved.remove<String>("gmail-expiry")
        work?.cancel()
        mutable.update { it.copy(busy = false) }
        run {
            callback.result?.let { proof -> repository.complete(it, GmailCompletion(callback.flowId, proof)) }
            reload(it)
            mutable.update { state -> state.copy(
                navigateToDashboard = callback.status == "authorized",
                message = when (callback.status) {
                    "authorized" -> "Gmail connected."
                    "denied" -> "Google authorization was cancelled."
                    else -> "Google could not complete authorization. Try connecting again."
                },
            ) }
        }
    }

    private fun run(task: suspend (AccountSession) -> Unit) {
        val active = session ?: return
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, message = null) }
        work = viewModelScope.launch {
            try {
                task(active)
            } catch (_: SessionExpired) {
                expire(active)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: HttpException) {
                val code = error.ledgerCode()
                mutable.update {
                    val status = if (code == "PROVIDER_REAUTH_REQUIRED") {
                        GmailStatus("reauthorization_required", it.status?.lastSuccess)
                    } else it.status
                    it.copy(message = gmailError(code), status = status)
                }
                if (error.code() == 409 || error.code() == 422) mutable.update { it.copy(retry = null) }
            } catch (_: Exception) {
                mutable.update { it.copy(message = "Could not reach Gmail synchronization. Saved progress can be resumed.") }
            } finally {
                if (session === active && currentCoroutineContext().isActive) mutable.update { it.copy(busy = false) }
            }
        }
    }
}

/** Continue only a running backend batch; use its canonical ID after coalescing. */
internal suspend fun advanceGmail(
    initial: GmailSyncRequest,
    send: suspend (GmailSyncRequest) -> GmailBatch,
    update: (GmailBatch) -> Unit,
): GmailBatch {
    var request = initial
    while (true) {
        val result = send(request)
        update(result)
        if (result.status != "running") return result
        request = GmailSyncRequest(result.id)
        delay(3_200)
    }
}

internal fun gmailError(code: String?): String = when (code) {
    "GMAIL_DISABLED", "GMAIL_IMPORT_DISABLED" -> "Gmail synchronization is not enabled on this server."
    "PROVIDER_REAUTH_REQUIRED" -> "Reconnect Gmail to resume the saved import."
    "GMAIL_BATCH_MAILBOX_CHANGED" -> "Reconnect the mailbox that started this import."
    "GMAIL_MESSAGE_UNAVAILABLE", "GMAIL_PAGE_UNAVAILABLE" -> "Gmail could not provide part of this import."
    "GMAIL_TEMPORARY_FAILURE", "GMAIL_PROVIDER_UNAVAILABLE" -> "Gmail is temporarily unavailable."
    else -> "Gmail synchronization could not finish. Saved progress can be resumed."
}
