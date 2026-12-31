package com.financetracker.presentation.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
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

    @Test
    fun screenSizeBucketsMatchWidthBreakpoints() {
        assertEquals(FinanceScreenSize.Compact, financeScreenSizeForWidth(320))
        assertEquals(FinanceScreenSize.Compact, financeScreenSizeForWidth(359))
        assertEquals(FinanceScreenSize.Standard, financeScreenSizeForWidth(360))
        assertEquals(FinanceScreenSize.Standard, financeScreenSizeForWidth(599))
        assertEquals(FinanceScreenSize.Expanded, financeScreenSizeForWidth(600))
        assertEquals(FinanceScreenSize.Expanded, financeScreenSizeForWidth(840))
    }

    @Test
    fun typographyAppliesFontFamilyAndScalesAcrossWidths() {
        val compact = financeTypography(screenWidthDp = 320, fontFamily = FontFamily.SansSerif)
        val standard = financeTypography(screenWidthDp = 412, fontFamily = FontFamily.SansSerif)
        val expanded = financeTypography(screenWidthDp = 720, fontFamily = FontFamily.SansSerif)

        listOf(compact, standard, expanded).forEach { typography ->
            allStyles(typography).forEach { style ->
                assertEquals(FontFamily.SansSerif, style.fontFamily)
                assertTrue("Expected readable size >= 12.sp, got ${style.fontSize}", style.fontSize.value >= 12f)
            }
            assertEquals(FontWeight.SemiBold, typography.displaySmall.fontWeight)
            assertEquals((-1).sp, typography.displaySmall.letterSpacing)
            assertEquals(FontWeight.SemiBold, typography.headlineMedium.fontWeight)
            assertEquals((-0.5).sp, typography.headlineMedium.letterSpacing)
            assertEquals(FontWeight.SemiBold, typography.titleLarge.fontWeight)
            assertEquals(FontWeight.SemiBold, typography.titleMedium.fontWeight)
        }

        assertTrue(compact.displaySmall.fontSize.value < standard.displaySmall.fontSize.value)
        assertTrue(standard.displaySmall.fontSize.value < expanded.displaySmall.fontSize.value)
        assertTrue(compact.headlineMedium.fontSize.value < standard.headlineMedium.fontSize.value)
        assertTrue(standard.headlineMedium.fontSize.value < expanded.headlineMedium.fontSize.value)
        assertTrue(compact.bodyLarge.fontSize.value < standard.bodyLarge.fontSize.value)
        assertTrue(standard.bodyLarge.fontSize.value < expanded.bodyLarge.fontSize.value)
        assertEquals("tnum", standard.titleMedium.tabularNumbers().fontFeatureSettings)
        assertTrue(GoogleSansFontFamily != FontFamily.SansSerif)
        assertEquals(GoogleSansFontFamily, financeTypography(screenWidthDp = 412).bodyLarge.fontFamily)
    }

    private fun allStyles(typography: Typography) = listOf(
        typography.displayLarge,
        typography.displayMedium,
        typography.displaySmall,
        typography.headlineLarge,
        typography.headlineMedium,
        typography.headlineSmall,
        typography.titleLarge,
        typography.titleMedium,
        typography.titleSmall,
        typography.bodyLarge,
        typography.bodyMedium,
        typography.bodySmall,
        typography.labelLarge,
        typography.labelMedium,
        typography.labelSmall,
    )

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
