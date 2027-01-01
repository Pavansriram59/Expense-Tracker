package com.financetracker.presentation.planning

import com.financetracker.domain.planning.Budget
import com.financetracker.domain.planning.CategoryTotal
import com.financetracker.domain.planning.MonthTotal
import com.financetracker.presentation.screens.formatCompactDate
import com.financetracker.presentation.screens.splitDisplayAmount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpendingChartsTest {
    @Test
    fun barsUseACommonVisualScaleAndClampOverages() {
        assertEquals(0.25f, chartFraction("25.00", 100.0))
        assertEquals(1f, chartFraction("120.01", 100.0))
        assertEquals(0f, chartFraction("-1.00", 100.0))
    }

    @Test
    fun barsTreatEmptyOrInvalidAmountsAndScalesAsEmpty() {
        assertEquals(0f, chartFraction("0.00", 0.0))
        assertEquals(0f, chartFraction("invalid", 100.0))
        assertEquals(0f, chartFraction("NaN", 100.0))
        assertEquals(0f, chartFraction("45.00", Double.POSITIVE_INFINITY))
    }

    @Test
    fun buildsRealMultiMonthTrendAndFlagsSingleMonthSampleFallback() {
        val realSeries = buildDashboardTrendPoints(
            currency = "INR",
            currentMonth = "2026-12",
            currentBalance = "1000.00",
            trend = listOf(
                MonthTotal("2026-10", "500.00", "200.00"),
                MonthTotal("2026-11", "400.00", "100.00"),
                MonthTotal("2026-12", "300.00", "500.00"),
            ),
        )
        assertFalse(realSeries.isSample)
        assertEquals(3, realSeries.points.size)
        assertEquals(1000.0, realSeries.points.last().balance, 0.001)
        assertEquals(1200.0, realSeries.points[1].balance, 0.001)
        assertEquals(900.0, realSeries.points[0].balance, 0.001)

        val fallback = buildDashboardTrendPoints(
            currency = "INR",
            currentMonth = "2026-12",
            currentBalance = "-272.00",
            trend = listOf(MonthTotal("2026-12", "0.00", "272.00")),
        )
        assertTrue(fallback.isSample)
        assertEquals(6, fallback.points.size)
        assertEquals("2026-12", fallback.points.last().monthKey)
    }

    @Test
    fun buildsNormalizedSpendingSlicesIgnoringZeroValues() {
        assertTrue(buildSpendingSlices(emptyList()).isEmpty())
        assertTrue(buildSpendingSlices(listOf(CategoryTotal("Food", "0.00"))).isEmpty())

        val single = buildSpendingSlices(listOf(CategoryTotal("Uncategorized", "272.00")))
        assertEquals(1, single.size)
        assertEquals(1f, single.first().fraction, 0.001f)

        val multi = buildSpendingSlices(
            listOf(
                CategoryTotal("Coffee", "100.00"),
                CategoryTotal("Rent", "300.00"),
                CategoryTotal("Zero", "0.00"),
            ),
        )
        assertEquals(2, multi.size)
        assertEquals("Rent", multi[0].name)
        assertEquals(0.75f, multi[0].fraction, 0.001f)
        assertEquals("Coffee", multi[1].name)
        assertEquals(0.25f, multi[1].fraction, 0.001f)
    }

    @Test
    fun computesOverallBudgetProgressStatesAccurately() {
        val noBudget = computeOverallBudgetProgress("INR", "272.00", emptyList())
        assertFalse(noBudget.hasBudget)
        assertEquals(0f, noBudget.fraction, 0.001f)

        val underBudget = computeOverallBudgetProgress(
            "INR",
            "250.00",
            listOf(
                Budget("b1", "2026-12", "Food", "INR", "600.00", 80, "200.00", "400.00", "0.00", "33.3", false, false),
                Budget("b2", "2026-12", "Travel", "INR", "400.00", 80, "50.00", "350.00", "0.00", "12.5", false, false),
            ),
        )
        assertTrue(underBudget.hasBudget)
        assertEquals(0.25f, underBudget.fraction, 0.001f)
        assertEquals(25, underBudget.percent)
        assertFalse(underBudget.isWarning)
        assertFalse(underBudget.isOverspent)
        assertEquals("₹1000.00", underBudget.limitText)
        assertEquals("₹750.00", underBudget.remainingText)

        val warning = computeOverallBudgetProgress(
            "INR",
            "850.00",
            listOf(Budget("b1", "2026-12", "Food", "INR", "1000.00", 80, "850.00", "150.00", "0.00", "85.0", true, false)),
        )
        assertTrue(warning.isWarning)
        assertFalse(warning.isOverspent)
        assertEquals("₹150.00", warning.remainingText)

        val over = computeOverallBudgetProgress(
            "INR",
            "1200.00",
            listOf(Budget("b1", "2026-12", "Food", "INR", "1000.00", 80, "1200.00", "0.00", "200.00", "120.0", true, true)),
        )
        assertTrue(over.isOverspent)
        assertEquals(1f, over.fraction, 0.001f)
        assertEquals("₹200.00", over.overageText)
        assertEquals("₹0.00", over.remainingText)
    }

    @Test
    fun scalesBudgetRingDiameterProportionallyWithinBounds() {
        assertEquals(156f, computeBudgetRingDiameterDp(availableWidthDp = 240f, fontScale = 1f), 0.01f)
        val phone = computeBudgetRingDiameterDp(availableWidthDp = 328f, fontScale = 1f)
        assertTrue(phone in 175f..190f)
        val largeFont = computeBudgetRingDiameterDp(availableWidthDp = 328f, fontScale = 1.5f)
        assertEquals(200f, largeFont, 0.01f)
        assertEquals(164f, computeBudgetRingDiameterDp(availableWidthDp = 0f, fontScale = 1f), 0.01f)
    }

    @Test
    fun splitsFormattedCurrencyAndFormatsCompactDate() {
        assertEquals("INR -272" to ".00", splitDisplayAmount("INR -272.00"))
        assertEquals("INR 12,480" to ".43", splitDisplayAmount("INR 12,480.43"))
        assertEquals("INR 100" to "", splitDisplayAmount("INR 100"))
        assertEquals("Dec 29", formatCompactDate("2026-12-29T10:15:00Z"))
        assertEquals("2026-12-29", formatCompactDate("2026-12-29"))
    }

    @Test
    fun computesBudgetBasedAndFallbackCategoryBreakdown() {
        val withBudget = buildCategoryBudgetBreakdown(
            categories = listOf(
                CategoryTotal("Food & dining", "272.00"),
                CategoryTotal("Uncategorized", "35.00"),
            ),
            totalSpent = "307.00",
            budgets = listOf(
                Budget("b1", "2026-12", "Food & dining", "INR", "1000.00", 80, "272.00", "728.00", "0.00", "27.2", false, false),
            ),
        )
        assertTrue(withBudget.hasBudget)
        assertEquals(1000.0, withBudget.totalBudget, 0.001)
        assertEquals(27.2, withBudget.slices[0].percent, 0.01)
        assertEquals(3.5, withBudget.slices[1].percent, 0.01)
        assertEquals(693.0, withBudget.remainingAmount, 0.001)
        assertEquals(69.3, withBudget.remainingPercent, 0.01)

        val overspent = buildCategoryBudgetBreakdown(
            categories = listOf(CategoryTotal("Food & dining", "1200.00")),
            totalSpent = "1200.00",
            budgets = listOf(
                Budget("b1", "2026-12", "Food & dining", "INR", "1000.00", 80, "1200.00", "0.00", "200.00", "120.0", true, true),
            ),
        )
        assertTrue(overspent.hasBudget)
        assertEquals(0.0, overspent.remainingAmount, 0.001)
        assertEquals(120.0, overspent.slices.single().percent, 0.01)

        val noBudget = buildCategoryBudgetBreakdown(
            categories = listOf(
                CategoryTotal("Food & dining", "272.00"),
                CategoryTotal("Uncategorized", "35.00"),
            ),
            totalSpent = "307.00",
            budgets = emptyList(),
        )
        assertFalse(noBudget.hasBudget)
        assertEquals(88.6, noBudget.slices[0].percent, 0.1)
        assertEquals(11.4, noBudget.slices[1].percent, 0.1)

        val empty = buildCategoryBudgetBreakdown(emptyList(), "0.00", emptyList())
        assertTrue(empty.slices.isEmpty())
    }

    @Test
    fun hitTestsDonutSlicesWithinRingBoundsOnly() {
        val slices = listOf(
            SpendingSlice("Food & dining", "250.00", 250.0, 0.25f, 25.0),
            SpendingSlice("Uncategorized", "250.00", 250.0, 0.25f, 25.0),
        )
        // Inside hole
        assertNull(hitTestDonutSlice(dx = 10f, dy = 0f, innerRadius = 50f, outerRadius = 80f, slices = slices))
        // Outside ring
        assertNull(hitTestDonutSlice(dx = 95f, dy = 0f, innerRadius = 50f, outerRadius = 80f, slices = slices))
        // Top-right (0..90 deg from 12 o'clock) -> first slice
        assertEquals("Food & dining", hitTestDonutSlice(dx = 45f, dy = -45f, innerRadius = 50f, outerRadius = 80f, slices = slices)?.name)
        // Bottom-right (90..180 deg) -> second slice
        assertEquals("Uncategorized", hitTestDonutSlice(dx = 45f, dy = 45f, innerRadius = 50f, outerRadius = 80f, slices = slices)?.name)
        // Left half (unspent budget remainder) -> null
        assertNull(hitTestDonutSlice(dx = -65f, dy = 0f, innerRadius = 50f, outerRadius = 80f, slices = slices))
    }

    @Test
    fun assignsDeterministicDistinctCategoryColors() {
        assertEquals(categoryChartColor("Food & dining", 0), categoryChartColor("Food & drinks", 3))
        assertNotEquals(categoryChartColor("Food & dining", 0), categoryChartColor("Uncategorized", 1))
        assertNotEquals(categoryChartColor("Food & dining", 0), categoryChartColor("Groceries", 0))
        assertEquals("uncategorized", categoryColorKey(""))
    }

    @Test
    fun usesExplicitTotalBudgetWithoutDoubleCountingCategoryLimits() {
        val total = Budget(
            "t1", "2026-12", "Total budget", "INR", "15000.00", 80,
            "307.00", "14693.00", "0.00", "2.05", false, false, isStanding = true, isTotal = true,
        )
        val food = Budget(
            "c1", "2026-12", "Food & dining", "INR", "4000.00", 80,
            "272.00", "3728.00", "0.00", "6.80", false, false, isStanding = true, isTotal = false,
        )
        val groceries = Budget(
            "c2", "2026-12", "Groceries", "INR", "5000.00", 80,
            "0.00", "5000.00", "0.00", "0.00", false, false, isStanding = true, isTotal = false,
        )
        assertEquals(15000.0, authoritativeTotalBudget(listOf(total, food, groceries)), 0.001)
        assertEquals(9000.0, authoritativeTotalBudget(listOf(food, groceries)), 0.001)

        val progress = computeOverallBudgetProgress("INR", "307.00", listOf(total, food, groceries))
        assertEquals(15000.0, progress.totalLimit, 0.001)

        val allocation = computeBudgetAllocation(total, listOf(food, groceries))
        assertTrue(allocation.hasTotalBudget)
        assertEquals(9000.0, allocation.allocated, 0.001)
        assertEquals(6000.0, allocation.unallocated, 0.001)
        assertFalse(allocation.isOverAllocated)

        val overAlloc = computeBudgetAllocation(
            total.copy(limit = "8000.00"),
            listOf(food, groceries),
        )
        assertTrue(overAlloc.isOverAllocated)
        assertEquals(-1000.0, overAlloc.unallocated, 0.001)
    }
}
