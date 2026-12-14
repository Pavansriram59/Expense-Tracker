package com.financetracker.presentation.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financetracker.domain.accounts.Account
import com.financetracker.domain.accounts.AccountDraft
import com.financetracker.domain.accounts.AccountRepository
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.accounts.SessionExpired
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface AccountEditor {
    data object Create : AccountEditor
    data class Edit(val account: Account) : AccountEditor
}

internal data class AccountsUiState(
    val signedIn: Boolean = false,
    val accounts: List<Account> = emptyList(),
    val editor: AccountEditor? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
)

@HiltViewModel
internal class AccountsViewModel @Inject constructor(private val repository: AccountRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(AccountsUiState())
    val state = mutableState.asStateFlow()
    private val mutableSession = MutableStateFlow<AccountSession?>(null)
    val activeSession = mutableSession.asStateFlow()
    private val session: AccountSession? get() = mutableSession.value
    private var cacheObserver: Job? = null

    fun signIn(email: String, password: String) = runOperation("Sign-in failed.") {
        val authenticated = repository.signIn(email, password)
        mutableSession.value = authenticated
        mutableState.update { it.copy(signedIn = true) }
        observe(authenticated.owner)
        refreshAccounts(authenticated)
    }

    fun signOut() = withSession("Could not revoke the remote session.") { active ->
        try {
            repository.signOut(active)
        } finally {
            clearSession()
        }
    }

    fun refresh() = withSession("Could not refresh accounts. Showing any cached accounts.") { active ->
        refreshAccounts(active)
    }

    fun openCreate() {
        if (session == null || state.value.busy) return
        mutableState.update { it.copy(editor = AccountEditor.Create, error = null, notice = null) }
    }

    fun openEdit(id: String) {
        if (session == null || state.value.busy) return
        val cached = state.value.accounts.firstOrNull { it.id == id } ?: return
        mutableState.update { it.copy(editor = AccountEditor.Edit(cached)) }
        withSession("Could not refresh account details. Showing the cached account.") { active ->
            val account = repository.detail(active, id)
            mutableState.update { it.copy(editor = AccountEditor.Edit(account)) }
        }
    }

    fun closeEditor() {
        if (!state.value.busy) mutableState.update { it.copy(editor = null, error = null) }
    }

    fun save(draft: AccountDraft) {
        val editor = state.value.editor ?: return
        val error = draft.validate(creating = editor == AccountEditor.Create)
        if (error != null) {
            mutableState.update { it.copy(error = error) }
            return
        }
        withSession("Could not confirm the save. Refresh the list before retrying.") { active ->
            when (editor) {
                AccountEditor.Create -> repository.create(active, draft)
                is AccountEditor.Edit -> repository.update(active, editor.account.id, draft)
            }
            mutableState.update { it.copy(editor = null, notice = "Account saved.") }
        }
    }

    fun archive(id: String) = withSession("Could not confirm the archive. Refresh before retrying.") { active ->
        repository.archive(active, id)
        mutableState.update { it.copy(editor = null, notice = "Account archived.") }
    }

    private fun observe(owner: String) {
        cacheObserver?.cancel()
        cacheObserver = viewModelScope.launch {
            try {
                repository.accounts(owner).collect { accounts -> mutableState.update { it.copy(accounts = accounts) } }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.update { it.copy(error = "Could not read the local account cache. Try refreshing.") }
            }
        }
    }

    private suspend fun refreshAccounts(active: AccountSession) {
        try {
            repository.refresh(active)
            if (cacheObserver?.isActive != true) observe(active.owner)
        } catch (error: SessionExpired) {
            throw error
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            mutableState.update { it.copy(error = "Could not refresh accounts. Showing any cached accounts.") }
        }
    }

    private fun clearSession() {
        mutableSession.value = null
        cacheObserver?.cancel()
        cacheObserver = null
        mutableState.value = AccountsUiState()
    }

    fun expireSession(expired: AccountSession) {
        if (session === expired) clearSession()
    }

    private fun withSession(error: String, action: suspend (AccountSession) -> Unit) {
        val active = session ?: return
        runOperation(error) { action(active) }
    }

    private fun runOperation(error: String, action: suspend () -> Unit) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                action()
            } catch (_: SessionExpired) {
                clearSession()
                mutableState.update { it.copy(error = "Your session ended. Sign in again.") }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.update { it.copy(error = error) }
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }
}
