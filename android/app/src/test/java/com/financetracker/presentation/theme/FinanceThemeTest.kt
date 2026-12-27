package com.financetracker.presentation.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class FinanceThemeTest {
    @Test
    fun lightThemeTextAndFinanceStatusesMeetNormalTextContrast() {
        assertPalette(LightColors, LightFinance)
    }

    @Test
    fun darkThemeTextAndFinanceStatusesMeetNormalTextContrast() {
        assertPalette(DarkColors, DarkFinance)
    }

    private fun assertPalette(scheme: ColorScheme, finance: FinanceColors) {
        assertContrast(scheme.onBackground, scheme.background)
        assertContrast(scheme.onSurface, scheme.surface)
        assertContrast(scheme.onSurfaceVariant, scheme.surface)
        assertContrast(scheme.onPrimary, scheme.primary)
        assertContrast(scheme.onPrimaryContainer, scheme.primaryContainer)
        assertContrast(scheme.onErrorContainer, scheme.errorContainer)
        assertContrast(scheme.onSecondaryContainer, scheme.secondaryContainer)
        listOf(finance.income, finance.expense, finance.savings, finance.warning, finance.settlement).forEach { color ->
            assertContrast(color, scheme.surface)
            assertContrast(color, scheme.secondaryContainer)
        }
    }

    private fun assertContrast(foreground: Color, background: Color) {
        val lighter = maxOf(foreground.luminance(), background.luminance())
        val darker = minOf(foreground.luminance(), background.luminance())
        val ratio = (lighter + 0.05f) / (darker + 0.05f)
        assertTrue("$foreground on $background has contrast $ratio", ratio >= 4.5f)
    }
}
