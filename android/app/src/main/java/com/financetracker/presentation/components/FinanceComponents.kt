package com.financetracker.presentation.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.financetracker.presentation.theme.FinanceSpacing

@Composable
internal fun FinanceCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val cardColors = CardDefaults.cardColors(
        containerColor = if (highlighted) colors.primaryContainer else colors.surface,
        contentColor = if (highlighted) colors.onPrimaryContainer else colors.onSurface,
    )
    val border = BorderStroke(1.dp, if (highlighted) colors.primary.copy(alpha = 0.25f) else colors.outlineVariant)
    val body: @Composable ColumnScope.() -> Unit = {
        Column(Modifier.padding(FinanceSpacing.medium), verticalArrangement = Arrangement.spacedBy(FinanceSpacing.small),
            content = content)
    }
    if (onClick == null) {
        Card(modifier.fillMaxWidth(), MaterialTheme.shapes.medium, cardColors, border = border, content = body)
    } else {
        Card(onClick, modifier.fillMaxWidth(), enabled, MaterialTheme.shapes.medium, cardColors,
            border = border, content = body)
    }
}

@Composable
internal fun FinanceButton(label: String, onClick: () -> Unit) {
    Button(onClick = onClick, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 48.dp)) { Text(label) }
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
        enabled = enabled, value = value, onValueChange = onValueChange, label = { Text(label) },
        modifier = modifier.fillMaxWidth(), singleLine = true, keyboardOptions = keyboardOptions,
        shape = MaterialTheme.shapes.small,
    )
}

@Composable
internal fun FinanceSection(title: String) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
}

@Composable
internal fun FinanceBadge(label: String, color: Color = MaterialTheme.colorScheme.onSecondaryContainer) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(label, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), color = color,
            style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun FinanceGlyph(icon: @Composable () -> Unit) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { icon() }
    }
}

@Composable
internal fun FinanceAmount(
    label: String,
    value: String,
    color: Color = MaterialTheme.colorScheme.onSurface,
    style: TextStyle = MaterialTheme.typography.titleLarge,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Text(value, style = style.copy(fontFeatureSettings = "tnum"), color = color)
    }
}

@Composable
internal fun FinanceProgress(fraction: Float, color: Color = MaterialTheme.colorScheme.primary) {
    LinearProgressIndicator(
        progress = { fraction }, modifier = Modifier.fillMaxWidth().height(6.dp),
        color = color, trackColor = MaterialTheme.colorScheme.surfaceVariant, gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

@Composable
internal fun FinanceEmptyState(title: String, message: String) {
    FinanceCard { StateCopy(title, message) }
}

@Composable
internal fun FinanceLoadingState(label: String) {
    Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(FinanceSpacing.small)) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
internal fun FinanceSkeleton(label: String) {
    FinanceLoadingState(label)
    FinanceCard {
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(FinanceSpacing.small)) {
                Surface(Modifier.size(40.dp), shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant) {}
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(Modifier.fillMaxWidth(0.58f).height(14.dp), shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant) {}
                    Surface(Modifier.fillMaxWidth(0.36f).height(10.dp), shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant) {}
                }
            }
        }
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
    Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}
