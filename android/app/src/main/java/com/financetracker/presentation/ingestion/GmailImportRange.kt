package com.financetracker.presentation.ingestion

import com.financetracker.data.ingestion.GmailSyncRequest
import com.financetracker.domain.transactions.IstZone
import com.financetracker.domain.transactions.parseUtcInstant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

internal const val MaxHistoricalImportDays: Long = 90L

private val LastSyncSameYearFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.ENGLISH)
private val LastSyncOtherYearFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, yyyy, h:mm a", Locale.ENGLISH)

/** Preset historical import windows expressed as inclusive calendar dates in [IstZone]. */
internal enum class ImportRangePreset(val label: String) {
    LAST_7_DAYS("Last 7d"),
    LAST_30_DAYS("Last 30d"),
    LAST_MONTH("Last month"),
    MAX_90_DAYS("Max 90d"),
    ;

    fun resolve(today: LocalDate = LocalDate.now(IstZone)): Pair<LocalDate, LocalDate> = when (this) {
        LAST_7_DAYS -> today.minusDays(6) to today
        LAST_30_DAYS -> today.minusDays(29) to today
        LAST_MONTH -> {
            val previous = YearMonth.from(today).minusMonths(1)
            previous.atDay(1) to previous.atEndOfMonth()
        }
        MAX_90_DAYS -> today.minusDays(MaxHistoricalImportDays - 1L) to today
    }
}

/** Validation outcome for a user-selected inclusive historical import window. */
internal sealed interface ImportRangeValidation {
    data object Incomplete : ImportRangeValidation
    data class Valid(val from: LocalDate, val toInclusive: LocalDate, val days: Long) : ImportRangeValidation
    data class Invalid(val message: String) : ImportRangeValidation
}

/** Validates an inclusive [from]..[toInclusive] calendar window against today and the 90-day API cap. */
internal fun validateImportRange(
    from: LocalDate?,
    toInclusive: LocalDate?,
    today: LocalDate = LocalDate.now(IstZone),
): ImportRangeValidation {
    if (from == null || toInclusive == null) return ImportRangeValidation.Incomplete
    if (from.isAfter(toInclusive)) {
        return ImportRangeValidation.Invalid("Start date must be on or before the end date.")
    }
    if (toInclusive.isAfter(today)) {
        return ImportRangeValidation.Invalid("End date cannot be in the future.")
    }
    val days = ChronoUnit.DAYS.between(from, toInclusive) + 1L
    if (days > MaxHistoricalImportDays) {
        return ImportRangeValidation.Invalid(
            "$days days selected. Choose $MaxHistoricalImportDays days or fewer per import.",
        )
    }
    return ImportRangeValidation.Valid(from, toInclusive, days)
}

/** Builds a historical [GmailSyncRequest], converting the inclusive UI end date to exclusive `date_to`. */
internal fun buildHistoricalSyncRequest(
    batchId: String,
    from: LocalDate,
    toInclusive: LocalDate,
): GmailSyncRequest = GmailSyncRequest(
    id = batchId,
    mode = "historical",
    from = from.toString(),
    to = toInclusive.plusDays(1).toString(),
)

/** Formats a nullable ISO-8601 sync timestamp concisely in [zone] without appending a timezone label. */
internal fun formatLastSync(
    iso: String?,
    zone: ZoneId = IstZone,
    today: LocalDate = LocalDate.now(zone),
): String {
    val trimmed = iso?.trim().orEmpty()
    if (trimmed.isEmpty()) return "Never"
    val instant = parseUtcInstant(trimmed) ?: return trimmed
    val zoned = instant.atZone(zone)
    val formatter = if (zoned.year == today.year) LastSyncSameYearFormatter else LastSyncOtherYearFormatter
    return zoned.format(formatter)
}
