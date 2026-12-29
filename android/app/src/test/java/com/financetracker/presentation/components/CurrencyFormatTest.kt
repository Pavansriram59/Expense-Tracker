package com.financetracker.presentation.components

import com.financetracker.presentation.screens.splitDisplayAmount
import org.junit.Assert.assertEquals
import org.junit.Test

class CurrencyFormatTest {
    @Test
    fun mapsKnownCurrenciesToSymbolsAndFallsBackGracefully() {
        assertEquals("₹", currencySymbol("INR"))
        assertEquals("₹", currencySymbol("inr"))
        assertEquals("$", currencySymbol("USD"))
        assertEquals("€", currencySymbol("EUR"))
        assertEquals("AUD", currencySymbol("aud"))
    }

    @Test
    fun formatsAmountsWithSignBeforeSymbol() {
        assertEquals("₹272.00", formatCurrencyAmount("INR", "272.00"))
        assertEquals("-₹272.00", formatCurrencyAmount("INR", "-272.00"))
        assertEquals("+₹850.00", formatCurrencyAmount("INR", "850.00", "+"))
        assertEquals("-₹272.00", formatCurrencyAmount("INR", "272.00", "-"))
        assertEquals("$12.50", formatCurrencyAmount("USD", "12.50"))
        assertEquals("AUD 12.50", formatCurrencyAmount("AUD", "12.50"))
    }

    @Test
    fun splitsRupeeFormattedAmountsCleanly() {
        assertEquals("-₹272" to ".00", splitDisplayAmount("-₹272.00"))
        assertEquals("₹12,480" to ".43", splitDisplayAmount("₹12,480.43"))
        assertEquals("₹0" to ".00", splitDisplayAmount("₹0.00"))
    }
}
