package com.financetracker.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.financetracker.presentation.theme.FinanceSpacing

@Composable
internal fun FinanceCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (highlighted) colors.primaryContainer else colors.surfaceContainer,
            contentColor = if (highlighted) colors.onPrimaryContainer else colors.onSurface,
        ),
    ) {
        Column(
            modifier = Modifier.padding(FinanceSpacing.large),
            verticalArrangement = Arrangement.spacedBy(FinanceSpacing.small),
        ) { content() }
    }
}

@Composable
internal fun FinanceButton(label: String, onClick: () -> Unit) {
    Button(onClick = onClick) { Text(label) }
}

@Composable
internal fun FinanceTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    enabled: Boolean = true,
) {
    OutlinedTextField(
        enabled = enabled,
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        keyboardOptions = keyboardOptions,
        shape = MaterialTheme.shapes.medium,
    )
}

@Composable
internal fun FinanceEmptyState(title: String, message: String) {
    FinanceCard { StateCopy(title, message) }
}

@Composable
internal fun FinanceLoadingState(label: String) {
    FinanceCard(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        CircularProgressIndicator(modifier = Modifier.size(32.dp))
        Text(label)
    }
}

@Composable
internal fun FinanceErrorState(title: String, message: String, retryLabel: String, onRetry: () -> Unit) {
    FinanceCard(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        StateCopy(title, message)
        FinanceButton(retryLabel, onRetry)
    }
}

@Composable
private fun StateCopy(title: String, message: String) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
    Text(message, style = MaterialTheme.typography.bodyMedium)
}
