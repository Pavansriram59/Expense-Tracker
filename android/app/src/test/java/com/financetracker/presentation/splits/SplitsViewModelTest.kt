package com.financetracker.presentation.splits

import androidx.lifecycle.viewModelScope
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.splits.GroupStatus
import com.financetracker.domain.splits.SplitChange
import com.financetracker.domain.splits.SplitGroup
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
            model.save(SplitChange.Group(id = null, name = "Goa Trip", memberIds = listOf("friend")))
            advanceUntilIdle()
            assertEquals(1, model.state.value.data?.groups?.size)
            assertEquals(GroupStatus.SETTLED, model.state.value.data?.groups?.first()?.status)
            model.save(SplitChange.DeleteGroup("group-1"))
            advanceUntilIdle()
            assertEquals(0, model.state.value.data?.groups?.size)
            model.save(SplitChange.DeleteFriend("friend"))
            advanceUntilIdle()
            assertEquals(listOf("friend"), repository.deletedFriends)
            model.bind(null) {}
            assertNull(model.state.value.data)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    private class RecordingRepository : SplitRepository {
        val keys = mutableListOf<String>()
        val deletedFriends = mutableListOf<String>()
        private val groups = mutableListOf<SplitGroup>()
        private val snapshot = MutableStateFlow<SplitWorkspace?>(null)

        override fun observe(owner: String) = snapshot

        override suspend fun refresh(session: AccountSession, page: Int) {
            snapshot.value = SplitWorkspace(
                emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), page, false, groups.toList(),
            )
        }

        override suspend fun change(session: AccountSession, change: SplitChange, key: String) {
            keys += key
            if (keys.size == 1) throw IOException("Synthetic response loss.")
            when (change) {
                is SplitChange.Group -> if (change.id == null) {
                    groups += SplitGroup(
                        id = "group-1",
                        name = change.name.orEmpty(),
                        description = change.description,
                        archived = false,
                        version = 1,
                        memberIds = change.memberIds,
                        billIds = emptyList(),
                        totalGross = mapOf("INR" to "100.00"),
                        totalOutstanding = mapOf("INR" to "0.00"),
                        status = GroupStatus.SETTLED,
                        settledAt = "2026-12-31T10:00:00Z",
                    )
                }
                is SplitChange.DeleteGroup -> groups.removeAll { it.id == change.id }
                is SplitChange.DeleteFriend -> deletedFriends += change.id
                else -> Unit
            }
        }

        override suspend fun expense(session: AccountSession, transactionId: String) =
            com.financetracker.domain.splits.Expense(transactionId, "Synthetic expense", "INR", "10.00", 1)
    }
}
