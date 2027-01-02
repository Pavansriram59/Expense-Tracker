package com.financetracker.presentation.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financetracker.domain.accounts.Account
import com.financetracker.domain.accounts.AccountDraft
import com.financetracker.domain.accounts.AccountRepository
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.accounts.AccountSessions
import com.financetracker.domain.accounts.AccountType
import com.financetracker.domain.accounts.SessionExpired
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import retrofit2.HttpException

internal sealed interface AccountEditor {
    data class Create(val initialType: AccountType = AccountType.BANK) : AccountEditor
    data class Edit(val account: Account) : AccountEditor
}

internal data class AccountsUiState(
    val signedIn: Boolean = false,
    val restoring: Boolean = true,
    val registered: Boolean = false,
    val accounts: List<Account> = emptyList(),
    val editor: AccountEditor? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
)

@HiltViewModel
internal class AccountsViewModel @Inject constructor(
    private val repository: AccountRepository,
    private val sessions: AccountSessions,
) : ViewModel() {
    private val mutableState = MutableStateFlow(AccountsUiState())
    val state = mutableState.asStateFlow()
    val activeSession = sessions.active
    private val session: AccountSession? get() = activeSession.value
    private var cacheObserver: Job? = null

    init {
        viewModelScope.launch {
            try {
                sessions.restore()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.update { it.copy(error = "Could not restore the local session. Sign in again.") }
            }
            var wasSignedIn = false
            activeSession.collect { active ->
                if (active == null) {
                    cacheObserver?.cancel()
                    cacheObserver = null
                    val message = if (wasSignedIn) "Sign in to resume any saved transaction changes." else null
                    mutableState.update {
                        AccountsUiState(restoring = false, busy = it.busy,
                            error = message ?: it.error, notice = it.notice, registered = it.registered)
                    }
                } else {
                    mutableState.update { it.copy(signedIn = true, restoring = false, registered = false) }
                    observe(active.owner)
                }
                wasSignedIn = active != null
            }
        }
    }

    fun signIn(email: String, password: String) = runOperation("Sign-in failed.") {
        val authenticated = repository.signIn(email, password)
        sessions.establish(authenticated)
        refreshAccounts(authenticated)
    }

    /** Use the existing registration endpoint, then let the user sign in explicitly. */
    fun register(name: String, email: String, password: String) = runOperation(
        "Could not confirm registration. If the account exists, try signing in.",
    ) {
        repository.register(name, email, password)
        mutableState.update { it.copy(registered = true, notice = "Account created. Sign in to continue.") }
    }

    fun clearAuthFeedback() {
        mutableState.update { it.copy(error = null, notice = null, registered = false) }
    }

    fun signOut() = withSession("Could not revoke the remote session.") { active ->
        sessions.clear(active)
        repository.signOut(active)
    }

    fun refresh() = withSession("Could not refresh accounts. Showing any cached accounts.") { active ->
        refreshAccounts(active)
    }

    fun openCreate() = openCreate(AccountType.BANK)

    fun openCreate(initialType: AccountType) {
        if (session == null || state.value.busy) return
        mutableState.update { it.copy(editor = AccountEditor.Create(initialType), error = null, notice = null) }
    }

    fun openEdit(id: String) {
        if (session == null || state.value.busy || state.value.editor != null) return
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
        val error = draft.validate(creating = editor is AccountEditor.Create)
        if (error != null) {
            mutableState.update { it.copy(error = error) }
            return
        }
        withSession("Could not confirm the save. Refresh the list before retrying.") { active ->
            when (editor) {
                is AccountEditor.Create -> repository.create(active, draft)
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

    fun expireSession(expired: AccountSession) {
        viewModelScope.launch { sessions.clear(expired) }
    }

    private fun withSession(error: String, action: suspend (AccountSession) -> Unit) {
        val active = session ?: return
        runOperation(error) { action(active) }
    }

    private fun runOperation(error: String, action: suspend () -> Unit) {
        if (state.value.busy) return
        val started = session
        mutableState.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                action()
            } catch (_: SessionExpired) {
                (started ?: session)?.let { sessions.clear(it) }
                mutableState.update { it.copy(error = "Your session ended. Sign in again.") }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutableState.update { it.copy(error = describeError(failure, error)) }
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }

    private fun describeError(failure: Exception, fallback: String): String = when (failure) {
        is HttpException -> when (failure.code()) {
            401 -> "Invalid email or password."
            422 -> "Enter a valid email and password."
            429 -> "Too many attempts. Please wait and try again."
            in 500..599 -> "Server error (${failure.code()}). Please try again shortly."
            else -> "$fallback (HTTP ${failure.code()})"
        }
        is SocketTimeoutException -> "Server took too long to respond. Try again."
        is UnknownHostException -> "Cannot reach server. Check your internet connection."
        is SSLException -> "Secure connection failed. Check your device date and time."
        is IOException -> "Network error. Check your connection and try again."
        else -> "$fallback (${failure::class.simpleName ?: "Unknown error"})"
    }
}
