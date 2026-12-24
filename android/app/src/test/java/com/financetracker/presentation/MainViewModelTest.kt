package com.financetracker.presentation

import org.junit.Assert.assertEquals
import org.junit.Test

class MainViewModelTest {
    @Test
    fun `app shell is ready without loading remote or local data`() {
        assertEquals(MainUiState.Ready, MainViewModel().uiState.value)
    }
}
