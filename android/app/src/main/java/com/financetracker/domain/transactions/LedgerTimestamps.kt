package com.financetracker.domain.transactions

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Canonical display timezone for the user interface (India Standard Time). */
internal val IstZone: ZoneId = ZoneId.of("Asia/Kolkata")

private val DateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ENGLISH)
private val ShortMonthDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
private val TimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

/** Parses an ISO-8601 timestamp string (offset or UTC Z) into an [Instant]. */
internal fun parseUtcInstant(value: String): Instant? {
    val trimmed = value.trim()
    if (trimmed.isEmpty()) return null
    return runCatching { OffsetDateTime.parse(trimmed).toInstant() }.getOrNull()
        ?: runCatching { Instant.parse(trimmed) }.getOrNull()
}

/** Normalizes a timestamp string to canonical UTC ISO-8601 with trailing `Z`. */
internal fun normalizeUtcTimestamp(value: String): String? = parseUtcInstant(value)?.toString()

/** Formats an ISO-8601 timestamp as `YYYY-MM-DD` in [zone], falling back to the leading 10 characters. */
internal fun formatTransactionDate(raw: String, zone: ZoneId = IstZone): String {
    val instant = parseUtcInstant(raw) ?: return raw.trim().take(10)
    return instant.atZone(zone).format(DateFormatter)
}

/** Formats an ISO-8601 timestamp as `h:mm AM/PM` in [zone], or null when unparseable. */
internal fun formatTransactionTime(raw: String, zone: ZoneId = IstZone): String? {
    val instant = parseUtcInstant(raw) ?: return null
    return instant.atZone(zone).format(TimeFormatter).uppercase(Locale.ENGLISH)
}

/** Formats an ISO-8601 timestamp as `YYYY-MM-DD · h:mm AM/PM` in [zone] for display. */
internal fun formatTransactionDateTime(raw: String, zone: ZoneId = IstZone): String {
    val date = formatTransactionDate(raw, zone)
    val time = formatTransactionTime(raw, zone) ?: return date
    return "$date · $time"
}

/** Formats an ISO-8601 timestamp as `MMM d · h:mm AM/PM` (e.g. `Dec 25 · 11:55 AM`) for compact rows. */
internal fun formatCompactTransactionDateTime(raw: String, zone: ZoneId = IstZone): String {
    val instant = parseUtcInstant(raw) ?: return raw.trim().take(10)
    val date = instant.atZone(zone).format(ShortMonthDateFormatter)
    val time = formatTransactionTime(raw, zone) ?: return date
    return "$date · $time"
}

/**
 * Replaces the calendar date in [baseTimestamp] with [newDateText] (`YYYY-MM-DD`) in [zone],
 * keeping the original hours/minutes intact and returning a canonical UTC ISO-8601 string.
 * Returns the raw trimmed input when [newDateText] is not yet a valid calendar date.
 */
internal fun replaceDateKeepingTime(
    newDateText: String,
    baseTimestamp: String,
    zone: ZoneId = IstZone,
): String {
    val trimmed = newDateText.trim()
    val date = runCatching { LocalDate.parse(trimmed, DateFormatter) }.getOrNull() ?: return trimmed
    val time = parseUtcInstant(baseTimestamp)?.atZone(zone)?.toLocalTime() ?: LocalTime.now(zone)
    return date.atTime(time).atZone(zone).toInstant().toString()
}
