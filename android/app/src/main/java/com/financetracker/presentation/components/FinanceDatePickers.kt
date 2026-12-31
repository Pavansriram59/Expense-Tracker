package com.financetracker.presentation.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.financetracker.R
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Locale

private const val MinPickerYear = 1900
private const val MaxPickerYear = 9998

/** Converts a calendar [LocalDate] to UTC midnight epoch millis for Material 3 DatePicker. */
internal fun localDateToUtcMillis(date: LocalDate): Long =
    date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

/** Converts Material 3 DatePicker UTC millis back to a calendar [LocalDate] without timezone drift. */
internal fun utcMillisToLocalDate(millis: Long): LocalDate =
    Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

/** Formats a [LocalDate] as an ISO-8601 UTC start-of-day or end-of-day timestamp for ledger filters. */
internal fun formatIsoDateForFilter(date: LocalDate, endOfDay: Boolean): String =
    if (endOfDay) "${date}T23:59:59Z" else "${date}T00:00:00Z"

/** Safely parses a `YYYY-MM-DD` date or full ISO-8601 timestamp into a UTC [LocalDate]. */
internal fun parseLocalDateOrNull(value: String): LocalDate? {
    val trimmed = value.trim()
    if (trimmed.isEmpty()) return null
    return runCatching { LocalDate.parse(trimmed) }.getOrNull()
        ?: runCatching { Instant.parse(trimmed).atZone(ZoneOffset.UTC).toLocalDate() }.getOrNull()
}

/** Parses a `YYYY-MM` string or returns [fallback] when empty or malformed. */
internal fun parseYearMonthOrDefault(value: String, fallback: YearMonth): YearMonth =
    runCatching { YearMonth.parse(value.trim()) }.getOrDefault(fallback)

/**
 * Read-only Material 3 outlined date field that opens a UTC [DatePickerDialog] on tap.
 * Optional [onClear] adds a clear icon button when a value is set.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FinanceDateField(
    value: String,
    label: String,
    onDateSelected: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    placeholder: String? = null,
    onClear: (() -> Unit)? = null,
    displayFormatter: (LocalDate) -> String = { it.toString() },
) {
    var showPicker by remember { mutableStateOf(false) }
    val parsed = parseLocalDateOrNull(value)
    val displayText = parsed?.let(displayFormatter) ?: value
    val showClear = onClear != null && value.isNotBlank() && enabled
    val pickerDescription = stringResource(R.string.date_picker_open_cd, label)

    Box(modifier = modifier) {
        OutlinedTextField(
            value = displayText,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(label) },
            placeholder = placeholder?.let { { Text(it) } },
            singleLine = true,
            shape = MaterialTheme.shapes.small,
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showClear) {
                        IconButton(onClick = onClear!!) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = stringResource(R.string.date_picker_clear_cd),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Default.DateRange,
                        contentDescription = null,
                        modifier = Modifier.padding(end = if (showClear) 8.dp else 0.dp).size(20.dp),
                    )
                }
            },
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(end = if (showClear) 48.dp else 0.dp)
                .clickable(enabled = enabled, role = Role.Button) { showPicker = true }
                .semantics { contentDescription = pickerDescription },
        )
    }

    if (showPicker) {
        val initialDate = parsed ?: LocalDate.now(ZoneOffset.UTC)
        val initialMillis = localDateToUtcMillis(initialDate)
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialMillis,
            yearRange = MinPickerYear..MaxPickerYear,
            selectableDates = object : SelectableDates {
                override fun isSelectableYear(year: Int): Boolean = year in MinPickerYear..MaxPickerYear
            },
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val selectedMillis = datePickerState.selectedDateMillis
                        if (selectedMillis != null) {
                            onDateSelected(utcMillisToLocalDate(selectedMillis))
                        }
                        showPicker = false
                    },
                ) {
                    Text(stringResource(R.string.date_picker_ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) {
                    Text(stringResource(R.string.planning_cancel))
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

/**
 * Read-only Material 3 outlined month field (`YYYY-MM`) that opens a [FinanceSheet]
 * containing [FinanceMonthPickerContent] on tap.
 */
@Composable
internal fun FinanceMonthField(
    value: String,
    label: String,
    onMonthSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var showSheet by remember { mutableStateOf(false) }
    val pickerDescription = stringResource(R.string.month_picker_open_cd, label)

    Box(modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(label) },
            singleLine = true,
            shape = MaterialTheme.shapes.small,
            trailingIcon = {
                Icon(
                    imageVector = Icons.Default.DateRange,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable(enabled = enabled, role = Role.Button) { showSheet = true }
                .semantics { contentDescription = pickerDescription },
        )
    }

    if (showSheet) {
        var draft by remember(value) { mutableStateOf(value) }
        FinanceSheet(
            title = label,
            onDismiss = { showSheet = false },
            action = stringResource(R.string.planning_apply_month),
            onSubmit = {
                onMonthSelected(draft)
                showSheet = false
            },
        ) {
            FinanceMonthPickerContent(
                selectedMonth = draft,
                onSelect = { draft = it },
            )
        }
    }
}

/**
 * Compact year-stepper + 4x3 month grid picker for `YYYY-MM` selection without typing.
 */
@Composable
internal fun FinanceMonthPickerContent(
    selectedMonth: String,
    onSelect: (String) -> Unit,
) {
    val current = parseYearMonthOrDefault(selectedMonth, YearMonth.now(ZoneOffset.UTC))
    var displayedYear by remember(selectedMonth) { mutableIntStateOf(current.year.coerceIn(MinPickerYear, MaxPickerYear)) }
    val months = remember { Month.entries }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Year stepper
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { if (displayedYear > MinPickerYear) displayedYear-- },
                enabled = displayedYear > MinPickerYear,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.month_picker_prev_year),
                )
            }
            Text(
                text = displayedYear.toString(),
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = MaterialTheme.colorScheme.onSurface,
            )
            IconButton(
                onClick = { if (displayedYear < MaxPickerYear) displayedYear++ },
                enabled = displayedYear < MaxPickerYear,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.month_picker_next_year),
                )
            }
        }

        // 4x3 month grid
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            months.chunked(3).forEach { rowMonths ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowMonths.forEach { month ->
                        val candidate = YearMonth.of(displayedYear, month)
                        val isSelected = candidate == current
                        val shortLabel = month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
                        val fullLabel = month.getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " $displayedYear"
                        val shape = RoundedCornerShape(10.dp)
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(shape)
                                .clickable(role = Role.RadioButton) { onSelect(candidate.toString()) }
                                .semantics {
                                    selected = isSelected
                                    contentDescription = fullLabel
                                },
                            shape = shape,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                                },
                            ),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = shortLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
