package com.financetracker.presentation.planning

import androidx.lifecycle.viewModelScope
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.planning.PlanningChange
import com.financetracker.domain.planning.PlanningQuery
import com.financetracker.domain.planning.PlanningRepository
import com.financetracker.domain.planning.PlanningSnapshot
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlanningViewModelTest {
    @Test
    fun retainsCachedProjectionDuringNetworkFailureThenRefreshesAndIsolatesOwners() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repo = FakePlanningRepository()
        val model = PlanningViewModel(repo)
        try {
            model.bind(AccountSession("owner", "test-token")) {}
            model.load(PlanningQuery.Budgets("2026-12"))
            advanceUntilIdle()
            assertEquals(repo.cachedBudgets, model.state.value.snapshot)
            assertEquals("Cannot reach the service. Try again.", model.state.value.readError)
            repo.offline = false
            model.load(PlanningQuery.Budgets("2026-11"))
            advanceUntilIdle()
            assertEquals("planning:budgets:2026-11", model.state.value.query?.key)
            assertNull(model.state.value.readError)
            model.bind(null) {}
            assertFalse(model.state.value.signedIn)
            assertNull(model.state.value.snapshot)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun contributionSendsTheOriginalKeyAndRefreshesOnlyAfterSuccess() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repo = FakePlanningRepository()
        val model = PlanningViewModel(repo)
        try {
            model.bind(AccountSession("owner", "test-token")) {}
            model.load(PlanningQuery.Goals)
            advanceUntilIdle()
            val contribution = PlanningChange.Contribute("goal", "9.99", "stable-key")
            model.change(contribution, PlanningQuery.Goals) { error("Unexpected success") }
            advanceUntilIdle()
            assertTrue(model.state.value.writeError.orEmpty().isNotEmpty())
            repo.offline = false
            var completed = false
            model.change(contribution, PlanningQuery.Goals) { completed = true }
            advanceUntilIdle()
            assertEquals(listOf(contribution, contribution), repo.writes)
            assertTrue(completed)
            assertTrue(model.state.value.saved)
            assertEquals(PlanningSnapshot.Goals(emptyList()), model.state.value.snapshot)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun parsesExactAmountsAndBackendWarningsForDisplayAndCache() {
        val json = Json { ignoreUnknownKeys = true }
        val snapshot = json.decodeFromString<PlanningSnapshot.Report>(
            """
            {"currency":"INR","income":"12.00","expenses":"9.99","savings":"2.01",
             "date_from":"2026-12-01","date_to":"2026-12-31","categories":[{"name":"Food","amount":"9.99"}],
             "trend":[{"month":"2026-12","income":"12.00","expenses":"9.99"}],"goals":[],
             "budgets":[{"id":"budget","month":"2026-12","category":"Food","currency":"INR","limit_amount":"9.00",
             "threshold_percent":80,"spent":"9.99","remaining":"0.00","overspent_amount":"0.99",
             "utilization_percent":"111.00","threshold_reached":true,"overspent":true}]}
            """.trimIndent(),
        )
        assertEquals("9.99", snapshot.categories.single().amount)
        assertTrue(snapshot.budgets.single().thresholdReached)
        assertEquals(snapshot, Json.decodeFromString<PlanningSnapshot>(Json.encodeToString(PlanningSnapshot.serializer(), snapshot)))
        assertTrue(validDateRange("2026-11-30", "2026-12-02"))
        assertFalse(validDateRange("2026-11-30", "2028-11-01"))
    }

    private class FakePlanningRepository : PlanningRepository {
        var offline = true
        val cachedBudgets = PlanningSnapshot.Budgets(emptyList(), listOf("Food"))
        val writes = mutableListOf<PlanningChange>()

        override suspend fun cached(owner: String, query: PlanningQuery): PlanningSnapshot? =
            cachedBudgets.takeIf { owner == "owner" && query is PlanningQuery.Budgets }

        override suspend fun refresh(session: AccountSession, query: PlanningQuery): PlanningSnapshot {
            if (offline) throw IOException("Synthetic offline test")
            return if (query == PlanningQuery.Goals) PlanningSnapshot.Goals(emptyList()) else cachedBudgets
        }

        override suspend fun change(session: AccountSession, change: PlanningChange) {
            writes += change
            if (offline) throw IOException("Synthetic lost response")
        }
    }
}
