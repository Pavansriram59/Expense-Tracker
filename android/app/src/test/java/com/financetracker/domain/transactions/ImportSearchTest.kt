package com.financetracker.domain.transactions

import androidx.lifecycle.viewModelScope
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.presentation.transactions.ImportSearchViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ImportSearchTest {
    private val smsPosting = Posting(
        id = "p-1",
        accountId = "acc-1",
        destinationId = null,
        kind = LedgerKind.EXPENSE,
        amountMinor = 45000,
        originalMinor = 45000,
        currency = "INR",
        date = "2026-12-20T10:00:00Z",
        category = "Dining",
        description = "Metro Cafe",
        notes = "Lunch",
        method = "UPI",
        version = 1,
        voided = false,
        sources = listOf("SMS"),
    )

    private val manualPosting = smsPosting.copy(
        id = "p-manual",
        description = "Cash snack",
        sources = listOf("MANUAL"),
    )

    private val pendingCandidate = Candidate(
        id = "c-1",
        version = 2,
        source = "GMAIL",
        status = "PENDING",
        draft = PostingDraft(
            kind = LedgerKind.EXPENSE,
            accountId = "acc-1",
            amount = "1200.00",
            currency = "INR",
            date = "2026-12-22T08:00:00Z",
            category = "Utilities",
            description = "City Power Bill",
        ),
        sources = listOf("GMAIL"),
    )

    private val localSms = LocalSmsObservation(
        id = "sms-1",
        merchant = "Corner Coffee",
        amount = "240.00",
        currency = "INR",
        direction = "debit",
        kind = "payment",
        timestamp = "2026-12-28T09:15:00Z",
        accountReference = "XX1234",
        externalReference = "REF9988",
        submitted = false,
    )

    private val snapshot = ImportSearchSnapshot(
        importedTransactions = listOf(smsPosting),
        candidates = listOf(pendingCandidate),
        smsObservations = listOf(localSms),
    )

    @Test
    fun identifiesImportedSourcesAndIgnoresManualOnlyPostings() {
        assertTrue(smsPosting.isImportedSource())
        assertTrue(smsPosting.copy(sources = listOf("MANUAL", "GMAIL")).isImportedSource())
        assertFalse(manualPosting.isImportedSource())
        assertFalse(manualPosting.copy(sources = emptyList()).isImportedSource())
    }

    @Test
    fun filtersAcrossSourcesAndMultiTermQueries() {
        assertEquals(3, filterImportSearch(snapshot, "", ImportSearchFilter.ALL).size)
        assertEquals(
            listOf(ImportSearchResult.TransactionMatch(smsPosting)),
            filterImportSearch(snapshot, "metro 450.00", ImportSearchFilter.ALL),
        )
        assertEquals(
            listOf(ImportSearchResult.CandidateMatchRow(pendingCandidate)),
            filterImportSearch(snapshot, "power", ImportSearchFilter.PENDING),
        )
        assertEquals(
            listOf(ImportSearchResult.SmsMatch(localSms)),
            filterImportSearch(snapshot, "ref9988", ImportSearchFilter.SMS),
        )
        assertTrue(filterImportSearch(snapshot, "power", ImportSearchFilter.SMS).isEmpty())
    }

    @Test
    fun viewModelLoadsFiltersAndClearsOnSignOut() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val model = ImportSearchViewModel { snapshot }
        try {
            model.bind(AccountSession("owner-1", "synthetic-token"))
            advanceUntilIdle()
            assertTrue(model.state.value.loaded)
            assertEquals(3, model.state.value.results.size)

            model.updateQuery("coffee")
            assertEquals(listOf(ImportSearchResult.SmsMatch(localSms)), model.state.value.results)

            model.selectFilter(ImportSearchFilter.IMPORTED)
            assertTrue(model.state.value.results.isEmpty())

            model.bind(null)
            assertFalse(model.state.value.signedIn)
            assertTrue(model.state.value.results.isEmpty())
            assertTrue(model.state.value.snapshot.isEmpty)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }
}
