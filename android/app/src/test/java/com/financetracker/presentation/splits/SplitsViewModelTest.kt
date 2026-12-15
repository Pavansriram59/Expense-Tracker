package com.financetracker.presentation.splits

import androidx.lifecycle.viewModelScope
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.splits.SplitChange
import com.financetracker.domain.splits.SplitRepository
import com.financetracker.domain.splits.SplitWorkspace
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SplitsViewModelTest {
    @Test
    fun keepsTheCashKeyOnUnconfirmedFailureAndClearsTheOldOwnerSnapshotOnSignOut() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = RecordingRepository()
        val model = SplitsViewModel(repository)
        try {
            model.bind(AccountSession("owner", "synthetic")) {}
            advanceUntilIdle()
            model.prepareExpense("confirmed-payment")
            advanceUntilIdle()
            assertEquals("confirmed-payment", model.state.value.requestedExpense?.id)
            val receipt = SplitChange.Receipt("bill", "friend", "bank", "1.01")
            model.save(receipt)
            advanceUntilIdle()
            assertTrue(model.state.value.status is SplitStatus.Failed)

            model.save(receipt)
            advanceUntilIdle()
            assertEquals(repository.keys[0], repository.keys[1])
            assertTrue(model.state.value.status is SplitStatus.Saved)

            model.save(receipt)
            advanceUntilIdle()
            assertNotEquals(repository.keys[1], repository.keys[2])
            model.bind(null) {}
            assertNull(model.state.value.data)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    private class RecordingRepository : SplitRepository {
        val keys = mutableListOf<String>()
        private val snapshot = MutableStateFlow<SplitWorkspace?>(null)

        override fun observe(owner: String) = snapshot

        override suspend fun refresh(session: AccountSession, page: Int) {
            snapshot.value = SplitWorkspace(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), page, false)
        }

        override suspend fun change(session: AccountSession, change: SplitChange, key: String) {
            keys += key
            if (keys.size == 1) throw IOException("Synthetic response loss.")
        }

        override suspend fun expense(session: AccountSession, transactionId: String) =
            com.financetracker.domain.splits.Expense(transactionId, "Synthetic expense", "INR", "10.00", 1)
    }
}
