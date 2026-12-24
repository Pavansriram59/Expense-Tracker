package com.financetracker.presentation.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal object FinanceSpacing {
    val small = 8.dp
    val medium = 16.dp
    val large = 24.dp
    val section = 32.dp
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF086653),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC5F3E0),
    onPrimaryContainer = Color(0xFF103B30),
    secondaryContainer = Color(0xFFDCECE5),
    onSecondaryContainer = Color(0xFF18352C),
    background = Color(0xFFF5F8F6),
    onBackground = Color(0xFF172921),
    surface = Color(0xFFFCFEFD),
    onSurface = Color(0xFF172921),
    onSurfaceVariant = Color(0xFF43554D),
    surfaceContainer = Color(0xFFEAF1ED),
    outlineVariant = Color(0xFFCBD8D0),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9BDCC5),
    onPrimary = Color(0xFF00382C),
    primaryContainer = Color(0xFF174D40),
    onPrimaryContainer = Color(0xFFD1F4E6),
    secondaryContainer = Color(0xFF283F35),
    onSecondaryContainer = Color(0xFFD7EAE0),
    background = Color(0xFF101A16),
    onBackground = Color(0xFFE4EEE8),
    surface = Color(0xFF16221C),
    onSurface = Color(0xFFE4EEE8),
    onSurfaceVariant = Color(0xFFBACBC1),
    surfaceContainer = Color(0xFF1F2D25),
    outlineVariant = Color(0xFF43564B),
)

private val DefaultType = Typography()
private val FinanceType = Typography(
    headlineMedium = DefaultType.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = DefaultType.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = DefaultType.titleMedium.copy(fontWeight = FontWeight.SemiBold),
)

private val FinanceShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(22.dp),
)

@Composable
internal fun FinanceTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = FinanceType,
        shapes = FinanceShapes,
        content = content,
    )
}
