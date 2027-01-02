package com.financetracker.presentation.ingestion

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.financetracker.R
import com.financetracker.presentation.components.CalendarOutlineIcon
import com.financetracker.presentation.components.EditPencilIcon
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

internal enum class RangeEndpoint { START, END }

internal enum class DayBandRole { NONE, SINGLE, START, MIDDLE, END }

internal data class CalendarDayCell(
    val date: LocalDate?,
    val dayLabel: String,
    val bandRole: DayBandRole,
    val disabled: Boolean,
    val isToday: Boolean,
)

internal data class DateRangeSelection(
    val start: LocalDate?,
    val end: LocalDate?,
    val activeEndpoint: RangeEndpoint = RangeEndpoint.START,
)

private val MonthYearTitleFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
private val PillDateFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH)
private val StrictIsoFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.ENGLISH).withResolverStyle(ResolverStyle.STRICT)
private val StrictSlashFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ENGLISH).withResolverStyle(ResolverStyle.STRICT)
private val StrictMediumFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH).withResolverStyle(ResolverStyle.STRICT)
private val WeekdayHeaders = listOf("S", "M", "T", "W", "T", "F", "S")

/** Builds a Sunday-first 7-column calendar grid for [month] with continuous range-band metadata. */
internal fun monthGridCells(
    month: YearMonth,
    selection: DateRangeSelection,
    today: LocalDate,
): List<CalendarDayCell> {
    val firstOfMonth = month.atDay(1)
    val leadingBlanks = firstOfMonth.dayOfWeek.value % 7
    val cells = mutableListOf<CalendarDayCell>()
    repeat(leadingBlanks) {
        cells += CalendarDayCell(null, "", DayBandRole.NONE, disabled = true, isToday = false)
    }
    val start = selection.start
    val end = selection.end
    for (day in 1..month.lengthOfMonth()) {
        val date = month.atDay(day)
        val role = when {
            start != null && end != null && start == end && date == start -> DayBandRole.SINGLE
            start != null && end != null && date == start -> DayBandRole.START
            start != null && end != null && date == end -> DayBandRole.END
            start != null && end != null && date.isAfter(start) && date.isBefore(end) -> DayBandRole.MIDDLE
            start != null && end == null && date == start -> DayBandRole.SINGLE
            else -> DayBandRole.NONE
        }
        cells += CalendarDayCell(
            date = date,
            dayLabel = day.toString(),
            bandRole = role,
            disabled = date.isAfter(today),
            isToday = date == today,
        )
    }
    val remainder = cells.size % 7
    if (remainder != 0) {
        repeat(7 - remainder) {
            cells += CalendarDayCell(null, "", DayBandRole.NONE, disabled = true, isToday = false)
        }
    }
    return cells
}

/** Updates [current] when the user taps [tapped] on the calendar grid, ignoring future dates. */
internal fun onCalendarDayTapped(
    current: DateRangeSelection,
    tapped: LocalDate,
    today: LocalDate,
): DateRangeSelection {
    if (tapped.isAfter(today)) return current
    val start = current.start
    return if (current.activeEndpoint == RangeEndpoint.START || start == null || tapped.isBefore(start)) {
        DateRangeSelection(start = tapped, end = null, activeEndpoint = RangeEndpoint.END)
    } else {
        DateRangeSelection(start = start, end = tapped, activeEndpoint = RangeEndpoint.START)
    }
}

/** Strictly parses `YYYY-MM-DD`, `DD/MM/YYYY`, or `MMM d, YYYY` without rolling invalid dates. */
internal fun parseFlexibleDateInput(text: String): LocalDate? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    return listOf(StrictIsoFormatter, StrictSlashFormatter, StrictMediumFormatter)
        .firstNotNullOfOrNull { formatter ->
            runCatching { LocalDate.parse(trimmed, formatter) }.getOrNull()
        }
}

/** Returns true when navigating forward from [month] stays on or before [today]'s month. */
internal fun canAdvanceMonth(month: YearMonth, today: LocalDate): Boolean =
    month.isBefore(YearMonth.from(today))

/** Modal bottom sheet date-range picker matching the app's Soft Grouped List Material 3 aesthetic. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GmailDateRangeSheet(
    initialFrom: LocalDate?,
    initialTo: LocalDate?,
    today: LocalDate,
    onDismiss: () -> Unit,
    onApply: (LocalDate, LocalDate) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selection by remember {
        mutableStateOf(
            DateRangeSelection(
                start = initialFrom,
                end = initialTo,
                activeEndpoint = if (initialFrom != null && initialTo == null) RangeEndpoint.END else RangeEndpoint.START,
            ),
        )
    }
    var displayedMonth by remember {
        mutableStateOf(YearMonth.from(initialFrom ?: initialTo ?: today))
    }
    var inputMode by remember { mutableStateOf(false) }
    var startText by remember { mutableStateOf(initialFrom?.toString().orEmpty()) }
    var endText by remember { mutableStateOf(initialTo?.toString().orEmpty()) }

    val validation = remember(selection.start, selection.end, today) {
        validateImportRange(selection.start, selection.end, today)
    }
    val canNextMonth = canAdvanceMonth(displayedMonth, today)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = colors.surfaceContainerLow,
        sheetMaxWidth = 520.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Single-line header with Calendar <-> Input mode toggle
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.gmail_import_date_range),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                IconButton(
                    onClick = {
                        inputMode = !inputMode
                        if (inputMode) {
                            startText = selection.start?.toString().orEmpty()
                            endText = selection.end?.toString().orEmpty()
                        }
                    },
                ) {
                    Icon(
                        imageVector = if (inputMode) CalendarOutlineIcon else EditPencilIcon,
                        contentDescription = if (inputMode) "Switch to calendar picker" else "Switch to date input",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Balanced 2-column Start -> End summary pills (single line, no wrapping)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RangeSummaryPill(
                    label = "Start",
                    date = selection.start,
                    active = selection.activeEndpoint == RangeEndpoint.START,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        selection = selection.copy(activeEndpoint = RangeEndpoint.START)
                        selection.start?.let { displayedMonth = YearMonth.from(it) }
                    },
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                RangeSummaryPill(
                    label = "End",
                    date = selection.end,
                    active = selection.activeEndpoint == RangeEndpoint.END,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        selection = selection.copy(activeEndpoint = RangeEndpoint.END)
                        selection.end?.let { displayedMonth = YearMonth.from(it) }
                    },
                )
            }

            if (!inputMode) {
                CalendarRangeBody(
                    displayedMonth = displayedMonth,
                    selection = selection,
                    today = today,
                    canAdvance = canNextMonth,
                    onPrevMonth = { displayedMonth = displayedMonth.minusMonths(1) },
                    onNextMonth = { if (canNextMonth) displayedMonth = displayedMonth.plusMonths(1) },
                    onDayClick = { date ->
                        selection = onCalendarDayTapped(selection, date, today)
                        startText = selection.start?.toString().orEmpty()
                        endText = selection.end?.toString().orEmpty()
                    },
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val parsedStart = parseFlexibleDateInput(startText)
                        val parsedEnd = parseFlexibleDateInput(endText)
                        OutlinedTextField(
                            value = startText,
                            onValueChange = { value ->
                                startText = value
                                parseFlexibleDateInput(value)?.let { date ->
                                    selection = selection.copy(start = date)
                                    displayedMonth = YearMonth.from(date)
                                }
                            },
                            label = { Text("Start date") },
                            placeholder = { Text("YYYY-MM-DD") },
                            singleLine = true,
                            isError = startText.isNotBlank() && parsedStart == null,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = endText,
                            onValueChange = { value ->
                                endText = value
                                parseFlexibleDateInput(value)?.let { date ->
                                    selection = selection.copy(end = date)
                                }
                            },
                            label = { Text("End date") },
                            placeholder = { Text("YYYY-MM-DD") },
                            singleLine = true,
                            isError = endText.isNotBlank() && parsedEnd == null,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Text(
                        text = "Use YYYY-MM-DD or DD/MM/YYYY. Up to $MaxHistoricalImportDays days per import.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }

            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.7f))

            // Pinned footer with live day-count badge + Cancel/Apply
            val isError = validation is ImportRangeValidation.Invalid
            val badgeText = when (validation) {
                is ImportRangeValidation.Valid -> {
                    val unit = if (validation.days == 1L) "day" else "days"
                    "${validation.days} $unit · max $MaxHistoricalImportDays"
                }
                is ImportRangeValidation.Invalid -> validation.message
                ImportRangeValidation.Incomplete -> "Pick end date"
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(50))
                        .background(if (isError) colors.errorContainer else colors.surfaceContainerHigh)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = if (isError) colors.onErrorContainer else colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("Cancel") }
                val valid = validation as? ImportRangeValidation.Valid
                Button(
                    onClick = { if (valid != null) onApply(valid.from, valid.toInclusive) },
                    enabled = valid != null,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Apply")
                }
            }
        }
    }
}

@Composable
private fun RangeSummaryPill(
    label: String,
    date: LocalDate?,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    val bg = if (active) colors.primary.copy(alpha = 0.08f) else colors.surfaceContainer
    val borderColor = if (active) colors.primary else colors.outlineVariant.copy(alpha = 0.7f)
    val borderWidth = if (active) 2.dp else 1.dp

    Column(
        modifier = modifier
            .clip(shape)
            .border(borderWidth, borderColor, shape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
        )
        Text(
            text = date?.format(PillDateFormatter) ?: "Select",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (date != null) colors.onSurface else colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CalendarRangeBody(
    displayedMonth: YearMonth,
    selection: DateRangeSelection,
    today: LocalDate,
    canAdvance: Boolean,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onDayClick: (LocalDate) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val cells = remember(displayedMonth, selection, today) {
        monthGridCells(displayedMonth, selection, today)
    }
    val weeks = remember(cells) { cells.chunked(7) }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = onPrevMonth) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Previous month",
                    tint = colors.onSurface,
                )
            }
            Text(
                text = displayedMonth.format(MonthYearTitleFormatter),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
            )
            IconButton(onClick = onNextMonth, enabled = canAdvance) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Next month",
                    tint = if (canAdvance) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.35f),
                )
            }
        }

        Row(modifier = Modifier.fillMaxWidth()) {
            WeekdayHeaders.forEach { day ->
                Text(
                    text = day,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        weeks.forEach { week ->
            Row(modifier = Modifier.fillMaxWidth()) {
                week.forEach { cell ->
                    DayCell(
                        cell = cell,
                        modifier = Modifier.weight(1f),
                        onClick = { cell.date?.let(onDayClick) },
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun DayCell(
    cell: CalendarDayCell,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val bandColor = colors.primary.copy(alpha = 0.14f)
    val isEndpoint = cell.bandRole == DayBandRole.START ||
        cell.bandRole == DayBandRole.END ||
        cell.bandRole == DayBandRole.SINGLE

    Box(
        modifier = modifier.height(40.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (cell.date != null) {
            // Continuous tinted horizontal range band
            when (cell.bandRole) {
                DayBandRole.START -> Row(Modifier.fillMaxWidth().height(34.dp)) {
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.weight(1f).fillMaxHeight().background(bandColor))
                }
                DayBandRole.MIDDLE -> Box(
                    Modifier.fillMaxWidth().height(34.dp).background(bandColor),
                )
                DayBandRole.END -> Row(Modifier.fillMaxWidth().height(34.dp)) {
                    Box(Modifier.weight(1f).fillMaxHeight().background(bandColor))
                    Spacer(Modifier.weight(1f))
                }
                DayBandRole.SINGLE, DayBandRole.NONE -> Unit
            }

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (isEndpoint) colors.primary else Color.Transparent)
                    .then(
                        if (cell.isToday && !isEndpoint) {
                            Modifier.border(1.dp, colors.primary.copy(alpha = 0.6f), CircleShape)
                        } else Modifier,
                    )
                    .clickable(enabled = !cell.disabled, onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = cell.dayLabel,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = if (isEndpoint || cell.isToday) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = when {
                        isEndpoint -> colors.onPrimary
                        cell.disabled -> colors.onSurfaceVariant.copy(alpha = 0.35f)
                        else -> colors.onSurface
                    },
                )
            }
        }
    }
}
