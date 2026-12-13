package com.financetracker.presentation

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal sealed interface MainUiState {
    data object Ready : MainUiState
}

@HiltViewModel
internal class MainViewModel @Inject constructor() : ViewModel() {
    val uiState: StateFlow<MainUiState> = MutableStateFlow<MainUiState>(MainUiState.Ready).asStateFlow()
}
