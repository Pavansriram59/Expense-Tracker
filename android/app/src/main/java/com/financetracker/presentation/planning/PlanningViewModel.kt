package com.financetracker.presentation.planning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.accounts.SessionExpired
import com.financetracker.domain.planning.PlanningChange
import com.financetracker.domain.planning.PlanningFailure
import com.financetracker.domain.planning.PlanningQuery
import com.financetracker.domain.planning.PlanningRepository
import com.financetracker.domain.planning.PlanningSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class PlanningState(
    val query: PlanningQuery? = null, val snapshot: PlanningSnapshot? = null,
    val signedIn: Boolean = false, val loading: Boolean = false, val saving: Boolean = false,
    val readError: String? = null, val writeError: String? = null, val saved: Boolean = false,
)

/** Keep financial reads scoped to the active session and selected filter. */
@HiltViewModel
internal class PlanningViewModel @Inject constructor(private val repository: PlanningRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(PlanningState())
    val state = mutableState.asStateFlow()
    private var session: AccountSession? = null
    private var onExpired: (AccountSession) -> Unit = {}
    private var read: Job? = null
    private var write: Job? = null

    fun bind(active: AccountSession?, expire: (AccountSession) -> Unit) {
        onExpired = expire
        if (session === active) return
        session = active
        read?.cancel()
        write?.cancel()
        val query = state.value.query
        mutableState.value = PlanningState(query = query, signedIn = active != null)
        if (query != null && active != null) load(query)
    }

    fun load(query: PlanningQuery) {
        read?.cancel()
        val active = session
        mutableState.update {
            it.copy(query = query, snapshot = it.snapshot.takeIf { _ -> it.query == query },
                loading = active != null, readError = null, writeError = null, saved = it.saved && it.query == query)
        }
        if (active == null) return
        read = viewModelScope.launch {
            try {
                val cached = repository.cached(active.owner, query)
                if (cached != null) mutableState.update { it.copy(snapshot = cached) }
                val snapshot = repository.refresh(active, query)
                mutableState.update { it.copy(snapshot = snapshot, loading = false) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: SessionExpired) {
                expire(active)
            } catch (error: Exception) {
                mutableState.update { it.copy(loading = false, readError = error.messageForUser()) }
            }
        }
    }

    fun change(change: PlanningChange, destination: PlanningQuery, completed: () -> Unit) {
        val active = session ?: return
        if (write?.isActive == true) return
        val origin = state.value.query
        mutableState.update { it.copy(saving = true, writeError = null, saved = false) }
        write = viewModelScope.launch {
            try {
                repository.change(active, change)
                if (state.value.query == origin) {
                    load(destination)
                    mutableState.update { it.copy(saved = true) }
                    completed()
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: SessionExpired) {
                expire(active)
            } catch (error: Exception) {
                if (state.value.query == origin) mutableState.update { it.copy(writeError = error.messageForUser()) }
            } finally {
                if (session === active) mutableState.update { it.copy(saving = false) }
            }
        }
    }

    fun clearWriteFeedback() {
        mutableState.update { it.copy(writeError = null, saved = false) }
    }

    private fun expire(active: AccountSession) {
        if (session !== active) return
        bind(null, onExpired)
        onExpired(active)
    }

    private fun Exception.messageForUser() =
        if (this is PlanningFailure) message.orEmpty() else "Cannot reach the service. Try again."
}
