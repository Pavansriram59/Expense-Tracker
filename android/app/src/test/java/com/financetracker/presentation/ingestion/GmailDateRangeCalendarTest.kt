package com.financetracker.presentation.ingestion

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GmailDateRangeCalendarTest {
    private val today = LocalDate.of(2027, 1, 2)

    @Test
    fun buildsSundayFirstMonthGridWithContinuousBandRoles() {
        // Dec 1, 2026 is Tuesday -> 2 leading empty slots (Sun, Mon)
        val selection = DateRangeSelection(
            start = LocalDate.of(2026, 12, 27),
            end = LocalDate.of(2026, 12, 30),
        )
        val cells = monthGridCells(YearMonth.of(2026, 12), selection, today)
        assertEquals(0, cells.size % 7)
        assertNull(cells[0].date)
        assertNull(cells[1].date)
        assertEquals(LocalDate.of(2026, 12, 1), cells[2].date)

        val byDate = cells.mapNotNull { cell -> cell.date?.let { it to cell } }.toMap()
        assertEquals(DayBandRole.START, byDate.getValue(LocalDate.of(2026, 12, 27)).bandRole)
        assertEquals(DayBandRole.MIDDLE, byDate.getValue(LocalDate.of(2026, 12, 28)).bandRole)
        assertEquals(DayBandRole.MIDDLE, byDate.getValue(LocalDate.of(2026, 12, 29)).bandRole)
        assertEquals(DayBandRole.END, byDate.getValue(LocalDate.of(2026, 12, 30)).bandRole)
        assertEquals(DayBandRole.NONE, byDate.getValue(LocalDate.of(2026, 12, 31)).bandRole)
    }

    @Test
    fun handlesSingleDayRangeAndFutureDateDisabling() {
        val selection = DateRangeSelection(start = today, end = today)
        val cells = monthGridCells(YearMonth.of(2027, 1), selection, today)
        val byDate = cells.mapNotNull { cell -> cell.date?.let { it to cell } }.toMap()

        assertEquals(DayBandRole.SINGLE, byDate.getValue(today).bandRole)
        assertTrue(byDate.getValue(today).isToday)
        assertFalse(byDate.getValue(today).disabled)
        assertTrue(byDate.getValue(today.plusDays(1)).disabled)
    }

    @Test
    fun transitionsRangeSelectionOnTapAndIgnoresFutureDates() {
        val initial = DateRangeSelection(
            start = LocalDate.of(2026, 12, 27),
            end = LocalDate.of(2027, 1, 2),
            activeEndpoint = RangeEndpoint.START,
        )
        // Picking a future date is ignored
        assertEquals(initial, onCalendarDayTapped(initial, today.plusDays(1), today))

        // First tap sets start and switches active endpoint to END
        val afterStart = onCalendarDayTapped(initial, LocalDate.of(2026, 12, 20), today)
        assertEquals(
            DateRangeSelection(LocalDate.of(2026, 12, 20), null, RangeEndpoint.END),
            afterStart,
        )

        // Tapping earlier than start restarts range at tapped date
        val restarted = onCalendarDayTapped(afterStart, LocalDate.of(2026, 12, 10), today)
        assertEquals(
            DateRangeSelection(LocalDate.of(2026, 12, 10), null, RangeEndpoint.END),
            restarted,
        )

        // Tapping on or after start completes the range and resets active endpoint to START
        val completed = onCalendarDayTapped(restarted, LocalDate.of(2026, 12, 25), today)
        assertEquals(
            DateRangeSelection(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 25), RangeEndpoint.START),
            completed,
        )
    }

    @Test
    fun parsesFlexibleDateInputAndGuardsNextMonth() {
        assertEquals(LocalDate.of(2026, 12, 27), parseFlexibleDateInput("2026-12-27"))
        assertEquals(LocalDate.of(2026, 12, 27), parseFlexibleDateInput(" 27/12/2026 "))
        assertEquals(LocalDate.of(2027, 1, 2), parseFlexibleDateInput("Jan 2, 2027"))
        assertNull(parseFlexibleDateInput("2026-02-30"))
        assertNull(parseFlexibleDateInput("not-a-date"))

        assertTrue(canAdvanceMonth(YearMonth.of(2026, 12), today))
        assertFalse(canAdvanceMonth(YearMonth.of(2027, 1), today))
    }
}
