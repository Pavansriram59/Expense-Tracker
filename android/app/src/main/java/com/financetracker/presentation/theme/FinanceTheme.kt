package com.financetracker.presentation.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal object FinanceSpacing {
    val small = 8.dp
    val medium = 16.dp
    val large = 24.dp
}

internal data class FinanceColors(
    val income: Color,
    val expense: Color,
    val savings: Color,
    val warning: Color,
    val settlement: Color,
)

internal val LightFinance = FinanceColors(
    Color(0xFF176535), Color(0xFFA12B35), Color(0xFF444FB0), Color(0xFF6C4815), Color(0xFF346568),
)
internal val DarkFinance = FinanceColors(
    Color(0xFF77D692), Color(0xFFFFA7A7), Color(0xFFAEB7FF), Color(0xFFF1D190), Color(0xFF8FC6CD),
)
private val LocalFinanceColors = staticCompositionLocalOf { LightFinance }
internal val financeColors: FinanceColors @Composable get() = LocalFinanceColors.current

internal val LightColors = lightColorScheme(
    primary = Color(0xFF4B56B9),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6E8FF),
    onPrimaryContainer = Color(0xFF202763),
    secondary = Color(0xFF444B60),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE5E8F2),
    onSecondaryContainer = Color(0xFF343B51),
    background = Color(0xFFF4F5F8),
    onBackground = Color(0xFF151723),
    surface = Color.White,
    onSurface = Color(0xFF151723),
    onSurfaceVariant = Color(0xFF444B60),
    surfaceVariant = Color(0xFFE5E8F2),
    surfaceContainer = Color(0xFFEDF0F6),
    surfaceContainerLow = Color.White,
    surfaceContainerHigh = Color(0xFFE5E8F2),
    outline = Color(0xFF737887),
    outlineVariant = Color(0xFFDCE0E9),
    error = LightFinance.expense,
    onError = Color.White,
    errorContainer = Color(0xFFFFE7E8),
    onErrorContainer = Color(0xFF751B25),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFFAEB7FF),
    onPrimary = Color(0xFF202763),
    primaryContainer = Color(0xFF292F59),
    onPrimaryContainer = Color(0xFFE4E7FF),
    secondary = Color(0xFFD0D6E0),
    onSecondary = Color(0xFF282A32),
    secondaryContainer = Color(0xFF282A32),
    onSecondaryContainer = Color(0xFFD0D6E0),
    background = Color(0xFF010102),
    onBackground = Color(0xFFF7F8F8),
    surface = Color(0xFF101115),
    onSurface = Color(0xFFF7F8F8),
    onSurfaceVariant = Color(0xFFD0D6E0),
    surfaceVariant = Color(0xFF282A32),
    surfaceContainer = Color(0xFF17191E),
    surfaceContainerLow = Color(0xFF101115),
    surfaceContainerHigh = Color(0xFF1E2026),
    outline = Color(0xFF8A8F98),
    outlineVariant = Color(0xFF363944),
    error = DarkFinance.expense,
    onError = Color(0xFF551219),
    errorContainer = Color(0xFF3B1C20),
    onErrorContainer = Color(0xFFFFC3C3),
)

private val DefaultType = Typography()
private val FinanceType = Typography(
    displaySmall = DefaultType.displaySmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp),
    headlineMedium = DefaultType.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
    titleLarge = DefaultType.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = DefaultType.titleMedium.copy(fontWeight = FontWeight.SemiBold),
)

private val FinanceShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

@Composable
internal fun FinanceTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalFinanceColors provides if (darkTheme) DarkFinance else LightFinance) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = FinanceType,
            shapes = FinanceShapes,
            content = content,
        )
    }
}
