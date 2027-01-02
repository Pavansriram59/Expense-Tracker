package com.financetracker.presentation.ingestion

import com.financetracker.data.ingestion.GmailSyncRequest
import com.financetracker.domain.transactions.IstZone
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GmailImportRangeTest {
    private val today = LocalDate.of(2027, 1, 2)

    @Test
    fun formatsLastSyncInLocalIstWithoutTimezoneLabel() {
        assertEquals("Never", formatLastSync(null, IstZone, today))
        assertEquals("Never", formatLastSync("   ", IstZone, today))
        // 2027-01-02T05:31:07.677690Z == 2027-01-02 11:01 AM IST (same year -> omit year)
        assertEquals("Jan 2, 11:01 AM", formatLastSync("2027-01-02T05:31:07.677690Z", IstZone, today))
        // Midnight rollover UTC -> IST (Dec 31 20:00Z == Jan 1 01:30 AM IST)
        assertEquals("Jan 1, 1:30 AM", formatLastSync("2026-12-31T20:00:00Z", IstZone, today))
        // Different calendar year -> include year
        assertEquals("Dec 25, 2026, 11:01 AM", formatLastSync("2026-12-25T05:31:00Z", IstZone, today))
        // Unparseable fallback
        assertEquals("not-a-timestamp", formatLastSync("not-a-timestamp", IstZone, today))
    }

    @Test
    fun computesIstPresetsCorrectly() {
        assertEquals(
            LocalDate.of(2026, 12, 27) to LocalDate.of(2027, 1, 2),
            ImportRangePreset.LAST_7_DAYS.resolve(today),
        )
        assertEquals(
            LocalDate.of(2026, 12, 4) to LocalDate.of(2027, 1, 2),
            ImportRangePreset.LAST_30_DAYS.resolve(today),
        )
        assertEquals(
            LocalDate.of(2026, 12, 1) to LocalDate.of(2026, 12, 31),
            ImportRangePreset.LAST_MONTH.resolve(today),
        )
        assertEquals(
            LocalDate.of(2026, 10, 5) to LocalDate.of(2027, 1, 2),
            ImportRangePreset.MAX_90_DAYS.resolve(today),
        )
    }

    @Test
    fun validatesDateRangesAndEnforcesNinetyDayLimit() {
        assertEquals(ImportRangeValidation.Incomplete, validateImportRange(null, today, today))
        assertEquals(ImportRangeValidation.Incomplete, validateImportRange(today, null, today))

        val validOneDay = validateImportRange(today, today, today)
        assertEquals(ImportRangeValidation.Valid(today, today, 1), validOneDay)

        val validNinetyDays = validateImportRange(today.minusDays(89), today, today)
        assertEquals(ImportRangeValidation.Valid(today.minusDays(89), today, 90), validNinetyDays)

        val tooWide = validateImportRange(today.minusDays(90), today, today)
        assertTrue(tooWide is ImportRangeValidation.Invalid)
        assertTrue((tooWide as ImportRangeValidation.Invalid).message.contains("91"))

        val inverted = validateImportRange(LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 1), today)
        assertTrue(inverted is ImportRangeValidation.Invalid)

        val future = validateImportRange(LocalDate.of(2026, 12, 25), today.plusDays(1), today)
        assertTrue(future is ImportRangeValidation.Invalid)
    }

    @Test
    fun mapsInclusiveEndDateToExclusiveApiDateTo() {
        val request = buildHistoricalSyncRequest(
            batchId = "batch-uuid",
            from = LocalDate.of(2026, 12, 1),
            toInclusive = LocalDate.of(2026, 12, 25),
        )
        assertEquals(
            GmailSyncRequest(
                id = "batch-uuid",
                mode = "historical",
                from = "2026-12-01",
                to = "2026-12-26",
            ),
            request,
        )
    }
}
