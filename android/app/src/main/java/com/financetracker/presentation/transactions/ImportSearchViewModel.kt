package com.financetracker.presentation.transactions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.transactions.ImportSearchFilter
import com.financetracker.domain.transactions.ImportSearchRepository
import com.financetracker.domain.transactions.ImportSearchResult
import com.financetracker.domain.transactions.ImportSearchSnapshot
import com.financetracker.domain.transactions.filterImportSearch
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class ImportSearchState(
    val signedIn: Boolean = false,
    val query: String = "",
    val filter: ImportSearchFilter = ImportSearchFilter.ALL,
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val snapshot: ImportSearchSnapshot = ImportSearchSnapshot(),
    val results: List<ImportSearchResult> = emptyList(),
)

/** Manages offline search state over encrypted imported transactions, candidates, and SMS facts. */
@HiltViewModel
internal class ImportSearchViewModel @Inject constructor(
    private val repository: ImportSearchRepository,
) : ViewModel() {
    private val mutable = MutableStateFlow(ImportSearchState())
    val state = mutable.asStateFlow()
    private var session: AccountSession? = null
    private var loadJob: Job? = null

    fun bind(active: AccountSession?) {
        if (session === active) return
        loadJob?.cancel()
        session = active
        mutable.value = ImportSearchState(signedIn = active != null)
        if (active != null) refresh()
    }

    fun refresh() {
        val active = session ?: return
        loadJob?.cancel()
        mutable.update { it.copy(loading = true, error = null) }
        loadJob = viewModelScope.launch {
            try {
                val snapshot = repository.load(active.owner)
                if (session === active) {
                    mutable.update { current ->
                        current.copy(
                            loading = false,
                            loaded = true,
                            snapshot = snapshot,
                            results = filterImportSearch(snapshot, current.query, current.filter),
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (session === active) {
                    mutable.update {
                        it.copy(loading = false, loaded = true, error = "Could not read cached imports.")
                    }
                }
            }
        }
    }

    fun updateQuery(query: String) {
        mutable.update { current ->
            current.copy(
                query = query,
                results = filterImportSearch(current.snapshot, query, current.filter),
            )
        }
    }

    fun selectFilter(filter: ImportSearchFilter) {
        mutable.update { current ->
            current.copy(
                filter = filter,
                results = filterImportSearch(current.snapshot, current.query, filter),
            )
        }
    }
}
