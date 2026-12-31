package com.financetracker.presentation.components

import com.financetracker.domain.transactions.LedgerFilter
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FinanceDatePickersTest {
    @Test
    fun roundTripsLocalDatesThroughUtcMillisWithoutTimezoneDrift() {
        val dates = listOf(
            LocalDate.of(2024, 2, 29),
            LocalDate.of(2025, 1, 1),
            LocalDate.of(2026, 12, 31),
        )
        dates.forEach { date ->
            assertEquals(date, utcMillisToLocalDate(localDateToUtcMillis(date)))
        }
    }

    @Test
    fun formatsValidUtcIsoBoundsForLedgerFilter() {
        val from = formatIsoDateForFilter(LocalDate.of(2026, 12, 1), endOfDay = false)
        val to = formatIsoDateForFilter(LocalDate.of(2026, 12, 31), endOfDay = true)
        assertEquals("2026-12-01T00:00:00Z", from)
        assertEquals("2026-12-31T23:59:59Z", to)
        assertNull(LedgerFilter(from = from, to = to).validate())
    }

    @Test
    fun parsesDatesAndIsoTimestampsSafely() {
        assertEquals(LocalDate.of(2026, 12, 25), parseLocalDateOrNull("2026-12-25"))
        assertEquals(LocalDate.of(2026, 12, 25), parseLocalDateOrNull("2026-12-25T18:30:00Z"))
        assertNull(parseLocalDateOrNull(""))
        assertNull(parseLocalDateOrNull("not-a-date"))
    }

    @Test
    fun parsesYearMonthOrFallsBackSafely() {
        val fallback = YearMonth.of(2026, 12)
        assertEquals(YearMonth.of(2025, 7), parseYearMonthOrDefault("2025-07", fallback))
        assertEquals(fallback, parseYearMonthOrDefault("", fallback))
        assertEquals(fallback, parseYearMonthOrDefault("2026-13", fallback))
    }
}
