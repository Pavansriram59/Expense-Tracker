package com.financetracker.presentation.splits

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.accounts.SessionExpired
import com.financetracker.domain.splits.SplitChange
import com.financetracker.domain.splits.Expense
import com.financetracker.domain.splits.SplitFailure
import com.financetracker.domain.splits.SplitRepository
import com.financetracker.domain.splits.SplitWorkspace
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface SplitStatus {
    data object Idle : SplitStatus
    data object Working : SplitStatus
    data class Failed(val message: String) : SplitStatus
    data class Saved(val refreshFailed: Boolean = false) : SplitStatus
}

internal data class SplitUiState(
    val signedIn: Boolean = false,
    val data: SplitWorkspace? = null,
    val status: SplitStatus = SplitStatus.Idle,
    val requestedExpense: Expense? = null,
    val requestError: String? = null,
)

@HiltViewModel
internal class SplitsViewModel @Inject constructor(private val repository: SplitRepository) : ViewModel() {
    private val mutable = MutableStateFlow(SplitUiState())
    val state = mutable.asStateFlow()
    private var session: AccountSession? = null
    private var observer: Job? = null
    private var operation: Job? = null
    private var expenseRequest: Job? = null
    private var expireSession: (AccountSession) -> Unit = {}
    private val pendingKeys = mutableMapOf<SplitChange, String>()

    /** Clear prior owner data and observe the active owner's encrypted snapshots. */
    fun bind(active: AccountSession?, expire: (AccountSession) -> Unit) {
        expireSession = expire
        if (session === active) return
        observer?.cancel()
        operation?.cancel()
        expenseRequest?.cancel()
        operation = null
        session = active
        pendingKeys.clear()
        mutable.value = SplitUiState(signedIn = active != null)
        if (active != null) observer = viewModelScope.launch {
            try {
                repository.observe(active.owner).collect { snapshot ->
                    mutable.update { it.copy(data = snapshot) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutable.update { it.copy(status = SplitStatus.Failed("Could not read cached splits.")) }
            }
        }
        refresh(1)
    }

    /** Refresh from FastAPI, leaving cached information visible on failure. */
    fun refresh(page: Int = state.value.data?.page ?: 1) = run { active ->
        repository.refresh(active, page)
        SplitStatus.Idle
    }

    /** Load the canonical payment directly, including dates outside the visible split page. */
    fun prepareExpense(transactionId: String?) {
        expenseRequest?.cancel()
        mutable.update { it.copy(requestedExpense = null, requestError = null) }
        val active = session ?: return
        if (transactionId == null) return
        expenseRequest = viewModelScope.launch {
            try {
                val expense = repository.expense(active, transactionId)
                mutable.update { it.copy(requestedExpense = expense) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: SessionExpired) {
                expireSession(active)
                bind(null, expireSession)
            } catch (_: Exception) {
                mutable.update { it.copy(requestError = "Could not load the confirmed expense. Try again.") }
            }
        }
    }

    /** Retain each attempted cash request's key until the server confirms the write. */
    fun save(change: SplitChange) = run { active ->
        val key = pendingKeys.getOrPut(change) { UUID.randomUUID().toString() }
        repository.change(active, change, key)
        pendingKeys.remove(change)
        try {
            repository.refresh(active, state.value.data?.page ?: 1)
        } catch (error: CancellationException) {
            throw error
        } catch (error: SessionExpired) {
            throw error
        } catch (_: Exception) {
            return@run SplitStatus.Saved(refreshFailed = true)
        }
        SplitStatus.Saved()
    }

    /** Clear a previous completion message when beginning another edit. */
    fun dismissStatus() {
        if (state.value.status != SplitStatus.Working) mutable.update { it.copy(status = SplitStatus.Idle) }
    }

    private fun run(block: suspend (AccountSession) -> SplitStatus) {
        val active = session ?: return
        if (operation?.isActive == true) return
        mutable.update { it.copy(status = SplitStatus.Working) }
        operation = viewModelScope.launch {
            val status = try {
                block(active)
            } catch (error: CancellationException) {
                throw error
            } catch (_: SessionExpired) {
                expireSession(active)
                bind(null, expireSession)
                return@launch
            } catch (error: SplitFailure) {
                SplitStatus.Failed(error.message ?: "The split request was rejected.")
            } catch (_: Exception) {
                SplitStatus.Failed("Could not confirm the request. Check the connection and try again.")
            }
            mutable.update { it.copy(status = status) }
        }
    }
}
