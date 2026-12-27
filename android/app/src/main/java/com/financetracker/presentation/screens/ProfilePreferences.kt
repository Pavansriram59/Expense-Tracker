package com.financetracker.presentation.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.financetracker.presentation.accounts.AccountsViewModel
import com.financetracker.presentation.components.FinanceCard
import com.financetracker.presentation.components.FinanceMessage
import com.financetracker.presentation.components.FinanceSection

internal enum class Appearance(val label: String) {
    SYSTEM("System"), LIGHT("Light"), DARK("Dark");

    companion object {
        fun fromPreference(value: String?): Appearance = entries.firstOrNull { it.name == value } ?: SYSTEM
    }
}

@Composable
internal fun ProfilePreferences(
    model: AccountsViewModel, appearance: Appearance, onAppearance: (Appearance) -> Unit, onAccounts: () -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    FinanceSection("Profile")
    FinanceCard {
        Text(when {
            state.restoring -> "Restoring session…"
            state.signedIn -> "Signed in to TrueSpend"
            else -> "Not signed in"
        })
        state.error?.let { FinanceMessage(it, error = true) }
        FlowRow {
            TextButton(onClick = onAccounts) { Text(if (state.signedIn) "Open accounts" else "Sign in or register") }
            if (state.signedIn) TextButton(onClick = model::signOut, enabled = !state.busy) { Text("Sign out") }
        }
    }
    FinanceSection("Appearance")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Appearance.entries.forEach { option ->
            FilterChip(appearance == option, onClick = { onAppearance(option) }, label = { Text(option.label) })
        }
    }
}
