package com.financetracker.presentation.planning

import org.junit.Assert.assertEquals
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
}
