package com.financetracker.presentation.planning

import com.financetracker.domain.planning.Budget
import com.financetracker.domain.planning.Goal
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InsightsLogicTest {
    @Test
    fun resolvesPresetDateRangesRelativeToAnchorMonth() {
        val anchor = YearMonth.of(2026, 12)
        assertEquals("2026-12-01" to "2026-12-31", resolvePresetDateRange(InsightsRangePreset.ONE_MONTH, anchor))
        assertEquals("2026-10-01" to "2026-12-31", resolvePresetDateRange(InsightsRangePreset.THREE_MONTHS, anchor))
        assertEquals("2026-07-01" to "2026-12-31", resolvePresetDateRange(InsightsRangePreset.SIX_MONTHS, anchor))
        assertEquals("2026-01-01" to "2026-12-31", resolvePresetDateRange(InsightsRangePreset.ONE_YEAR, anchor))
    }

    @Test
    fun resolvesPresetDateRangesAcrossYearBoundary() {
        val anchor = YearMonth.of(2026, 2)
        assertEquals("2025-12-01" to "2026-02-28", resolvePresetDateRange(InsightsRangePreset.THREE_MONTHS, anchor))
        assertEquals("2025-09-01" to "2026-02-28", resolvePresetDateRange(InsightsRangePreset.SIX_MONTHS, anchor))
        assertEquals("2025-03-01" to "2026-02-28", resolvePresetDateRange(InsightsRangePreset.ONE_YEAR, anchor))
    }

    @Test
    fun formatsCompactInsightsRangeLabels() {
        assertEquals("Dec 2026", formatInsightsRangeLabel("2026-12-01", "2026-12-31"))
        assertEquals("Jul–Dec 2026", formatInsightsRangeLabel("2026-07-01", "2026-12-31"))
        assertEquals("Sep 2025–Feb 2026", formatInsightsRangeLabel("2025-09-01", "2026-02-28"))
        assertEquals("", formatInsightsRangeLabel(null, null))
        assertEquals("", formatInsightsRangeLabel("bad-date", "2026-12-31"))
    }

    @Test
    fun summarizesBudgetsAndGoalsCountsForCardSubtitle() {
        val empty = summarizeBudgetsAndGoals(emptyList(), emptyList())
        assertFalse(empty.hasAny)
        assertEquals(0, empty.budgetCount)
        assertEquals(0, empty.goalCount)

        val populated = summarizeBudgetsAndGoals(
            budgets = listOf(
                Budget("b1", "2026-12", "Food", "INR", "500.00", 80, "100.00", "400.00", "0.00", "20.0", false, false),
                Budget("b2", "2026-12", "Travel", "INR", "300.00", 80, "320.00", "0.00", "20.00", "106.7", true, true),
            ),
            goals = listOf(
                Goal("g1", "Emergency", "INR", "10000.00", null, "2500.00", "7500.00", "25.0", false),
            ),
        )
        assertTrue(populated.hasAny)
        assertEquals(2, populated.budgetCount)
        assertEquals(1, populated.goalCount)
        assertEquals(1, populated.overspentBudgetCount)
    }

    @Test
    fun formatsRangeChipTextWithPresetPrefixAndCompactRange() {
        assertEquals("6M · Jul–Dec 2026", formatRangeChipLabel("6M", "2026-07-01", "2026-12-31"))
        assertEquals("1M · Dec 2026", formatRangeChipLabel("1M", "2026-12-01", "2026-12-31"))
        assertEquals("Jul–Dec 2026", formatRangeChipLabel(null, "2026-07-01", "2026-12-31"))
        assertEquals("6M", formatRangeChipLabel("6M", null, null))
    }

    @Test
    fun formatsMonthChipLabelAsThreeLetterMonthAndYear() {
        assertEquals("Jan 2027", formatMonthChipLabel("2027-01"))
        assertEquals("Dec 2026", formatMonthChipLabel("2026-12"))
        assertEquals("Sep 2025", formatMonthChipLabel("2025-09"))
        assertEquals("invalid-month", formatMonthChipLabel("invalid-month"))
    }
}
