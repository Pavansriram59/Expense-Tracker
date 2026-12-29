package com.financetracker.presentation.accounts

import androidx.lifecycle.viewModelScope
import com.financetracker.domain.accounts.Account
import com.financetracker.domain.accounts.AccountDraft
import com.financetracker.domain.accounts.AccountRepository
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.accounts.AccountSessions
import com.financetracker.domain.accounts.AccountType
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccountsViewModelTest {
    @Test
    fun createsEditsArchivesAndClearsTheOwnerOnSignOut() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = RecordingRepository()
        val model = AccountsViewModel(repository, TestSessions())
        try {
            model.signIn("owner@example.com", "synthetic")
            advanceUntilIdle()
            model.openCreate()
            model.save(AccountDraft(name = "Card", type = AccountType.CREDIT_CARD, opening = "10"))
            assertNotNull(model.state.value.error)
            assertEquals(emptyList<String>(), repository.mutations)
            model.save(AccountDraft(name = "Card", type = AccountType.CREDIT_CARD, opening = "-10"))
            advanceUntilIdle()
            assertEquals(-1000L, model.state.value.accounts.single().currentMinor)
            model.openEdit("account")
            advanceUntilIdle()
            model.save(AccountDraft(name = "Renamed", type = AccountType.CREDIT_CARD, opening = "-25.00"))
            advanceUntilIdle()
            assertEquals(-2500L, model.state.value.accounts.single().openingMinor)
            model.archive("account")
            advanceUntilIdle()
            assertNotNull(model.state.value.accounts.single().archivedAt)
            assertEquals(listOf("create", "update", "archive"), repository.mutations)
            model.signOut()
            advanceUntilIdle()
            assertFalse(model.state.value.signedIn)
            assertEquals(emptyList<Account>(), model.state.value.accounts)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun registrationCreatesAProfileWithoutEstablishingASession() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = RecordingRepository()
        val sessions = TestSessions()
        val model = AccountsViewModel(repository, sessions)
        try {
            advanceUntilIdle()
            model.register("Sample User", "demo@example.com", "synthetic-password")
            advanceUntilIdle()
            assertEquals(listOf("register"), repository.mutations)
            assertTrue(model.state.value.registered)
            assertNull(sessions.active.value)
            assertFalse(model.state.value.signedIn)
            model.signIn("demo@example.com", "synthetic-password")
            advanceUntilIdle()
            assertTrue(model.state.value.signedIn)
            assertFalse(model.state.value.registered)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    private class TestSessions : AccountSessions {
        override val active = MutableStateFlow<AccountSession?>(null)
        override suspend fun restore() = Unit
        override suspend fun establish(session: AccountSession) { active.value = session }
        override suspend fun clear(expected: AccountSession): Boolean = active.compareAndSet(expected, null)
    }

    private class RecordingRepository : AccountRepository {
        override suspend fun register(name: String, email: String, password: String) {
            mutations += "register"
        }
        private val cache = MutableStateFlow<List<Account>>(emptyList())
        val mutations = mutableListOf<String>()

        override suspend fun signIn(email: String, password: String) = AccountSession("owner", "test-token")
        override suspend fun signOut(session: AccountSession) = Unit
        override fun accounts(owner: String) = cache.also { check(owner == "owner") }
        override suspend fun refresh(session: AccountSession) = Unit
        override suspend fun detail(session: AccountSession, id: String) = cache.value.single { it.id == id }
        override suspend fun create(session: AccountSession, draft: AccountDraft) {
            mutations += "create"
            cache.value = listOf(Account(
                "account", session.owner, draft.name, draft.type, "INR", -1000, -1000, null,
                "created", "updated", null,
            ))
        }

        override suspend fun update(session: AccountSession, id: String, draft: AccountDraft) {
            mutations += "update"
            val opening = com.financetracker.domain.accounts.toMinorUnits(draft.opening)
            cache.value = listOf(cache.value.single().copy(name = draft.name, openingMinor = opening, currentMinor = opening))
        }

        override suspend fun archive(session: AccountSession, id: String) {
            mutations += "archive"
            cache.value = listOf(cache.value.single().copy(archivedAt = "archived"))
        }
    }
}
