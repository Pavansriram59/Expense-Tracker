package com.financetracker.presentation.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.financetracker.R

/** Screen width buckets used to scale Compose typography without overriding user font scaling. */
internal enum class FinanceScreenSize {
    Compact,
    Standard,
    Expanded,
}

/** Shared Google Sans font family bundled in `android/app/src/main/res/font/` for offline use. */
internal val GoogleSansFontFamily: FontFamily = FontFamily(
    Font(R.font.google_sans_regular, FontWeight.Normal),
    Font(R.font.google_sans_medium, FontWeight.Medium),
    Font(R.font.google_sans_semibold, FontWeight.SemiBold),
    Font(R.font.google_sans_bold, FontWeight.Bold),
)

private val DefaultType = Typography()

/** Maps the current logical screen width in dp to a [FinanceScreenSize] bucket. */
internal fun financeScreenSizeForWidth(screenWidthDp: Int): FinanceScreenSize = when {
    screenWidthDp < 360 -> FinanceScreenSize.Compact
    screenWidthDp >= 600 -> FinanceScreenSize.Expanded
    else -> FinanceScreenSize.Standard
}

/** Returns a responsive Material 3 [Typography] applying [fontFamily] to all slots. */
internal fun financeTypography(
    screenWidthDp: Int,
    fontFamily: FontFamily = GoogleSansFontFamily,
): Typography = when (financeScreenSizeForWidth(screenWidthDp)) {
    FinanceScreenSize.Compact -> buildTypography(
        fontFamily = fontFamily,
        displayLarge = 50.sp to 56.sp,
        displayMedium = 40.sp to 46.sp,
        displaySmall = 30.sp to 36.sp,
        headlineLarge = 28.sp to 34.sp,
        headlineMedium = 24.sp to 30.sp,
        headlineSmall = 21.sp to 28.sp,
        titleLarge = 20.sp to 26.sp,
        titleMedium = 15.sp to 22.sp,
        titleSmall = 13.5.sp to 19.sp,
        bodyLarge = 15.sp to 22.sp,
        bodyMedium = 13.5.sp to 19.sp,
        bodySmall = 12.sp to 16.sp,
        labelLarge = 13.5.sp to 19.sp,
        labelMedium = 12.sp to 16.sp,
        labelSmall = 12.sp to 16.sp,
    )

    FinanceScreenSize.Standard -> buildTypography(
        fontFamily = fontFamily,
        displayLarge = 57.sp to 64.sp,
        displayMedium = 45.sp to 52.sp,
        displaySmall = 36.sp to 44.sp,
        headlineLarge = 32.sp to 40.sp,
        headlineMedium = 28.sp to 36.sp,
        headlineSmall = 24.sp to 32.sp,
        titleLarge = 22.sp to 28.sp,
        titleMedium = 16.sp to 24.sp,
        titleSmall = 14.sp to 20.sp,
        bodyLarge = 16.sp to 24.sp,
        bodyMedium = 14.sp to 20.sp,
        bodySmall = 12.sp to 16.sp,
        labelLarge = 14.sp to 20.sp,
        labelMedium = 12.sp to 16.sp,
        labelSmall = 12.sp to 16.sp,
    )

    FinanceScreenSize.Expanded -> buildTypography(
        fontFamily = fontFamily,
        displayLarge = 60.sp to 68.sp,
        displayMedium = 48.sp to 56.sp,
        displaySmall = 40.sp to 48.sp,
        headlineLarge = 36.sp to 44.sp,
        headlineMedium = 30.sp to 38.sp,
        headlineSmall = 26.sp to 34.sp,
        titleLarge = 24.sp to 30.sp,
        titleMedium = 17.sp to 24.sp,
        titleSmall = 15.sp to 21.sp,
        bodyLarge = 17.sp to 26.sp,
        bodyMedium = 15.sp to 22.sp,
        bodySmall = 13.sp to 18.sp,
        labelLarge = 15.sp to 21.sp,
        labelMedium = 13.sp to 18.sp,
        labelSmall = 12.sp to 16.sp,
    )
}

/** Applies tabular numeral shaping for financial amounts and KPI figures. */
internal fun TextStyle.tabularNumbers(): TextStyle = copy(fontFeatureSettings = "tnum")

private fun buildTypography(
    fontFamily: FontFamily,
    displayLarge: Pair<TextUnit, TextUnit>,
    displayMedium: Pair<TextUnit, TextUnit>,
    displaySmall: Pair<TextUnit, TextUnit>,
    headlineLarge: Pair<TextUnit, TextUnit>,
    headlineMedium: Pair<TextUnit, TextUnit>,
    headlineSmall: Pair<TextUnit, TextUnit>,
    titleLarge: Pair<TextUnit, TextUnit>,
    titleMedium: Pair<TextUnit, TextUnit>,
    titleSmall: Pair<TextUnit, TextUnit>,
    bodyLarge: Pair<TextUnit, TextUnit>,
    bodyMedium: Pair<TextUnit, TextUnit>,
    bodySmall: Pair<TextUnit, TextUnit>,
    labelLarge: Pair<TextUnit, TextUnit>,
    labelMedium: Pair<TextUnit, TextUnit>,
    labelSmall: Pair<TextUnit, TextUnit>,
): Typography = Typography(
    displayLarge = DefaultType.displayLarge.sized(fontFamily, displayLarge),
    displayMedium = DefaultType.displayMedium.sized(fontFamily, displayMedium),
    displaySmall = DefaultType.displaySmall.sized(fontFamily, displaySmall).copy(
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-1).sp,
    ),
    headlineLarge = DefaultType.headlineLarge.sized(fontFamily, headlineLarge),
    headlineMedium = DefaultType.headlineMedium.sized(fontFamily, headlineMedium).copy(
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.5).sp,
    ),
    headlineSmall = DefaultType.headlineSmall.sized(fontFamily, headlineSmall),
    titleLarge = DefaultType.titleLarge.sized(fontFamily, titleLarge).copy(
        fontWeight = FontWeight.SemiBold,
    ),
    titleMedium = DefaultType.titleMedium.sized(fontFamily, titleMedium).copy(
        fontWeight = FontWeight.SemiBold,
    ),
    titleSmall = DefaultType.titleSmall.sized(fontFamily, titleSmall),
    bodyLarge = DefaultType.bodyLarge.sized(fontFamily, bodyLarge),
    bodyMedium = DefaultType.bodyMedium.sized(fontFamily, bodyMedium),
    bodySmall = DefaultType.bodySmall.sized(fontFamily, bodySmall),
    labelLarge = DefaultType.labelLarge.sized(fontFamily, labelLarge),
    labelMedium = DefaultType.labelMedium.sized(fontFamily, labelMedium),
    labelSmall = DefaultType.labelSmall.sized(fontFamily, labelSmall),
)

private fun TextStyle.sized(
    fontFamily: FontFamily,
    metrics: Pair<TextUnit, TextUnit>,
): TextStyle = copy(
    fontFamily = fontFamily,
    fontSize = metrics.first,
    lineHeight = metrics.second,
)
