"""Calendar date windows shared by budgets, financial reporting, and recurring schedules."""

from datetime import UTC, date, datetime, time, timedelta, timezone
from typing import Annotated

from pydantic import AfterValidator, StringConstraints

from app.core.exceptions import ValidationException

IST = timezone(timedelta(hours=5, minutes=30), name="IST")


def _supported_month(value: str) -> str:
    if not 1900 <= int(value[:4]) <= 9998:
        raise ValueError("Month must be between 1900 and 9998.")
    return value


Month = Annotated[
    str, StringConstraints(pattern=r"^[0-9]{4}-(0[1-9]|1[0-2])$"), AfterValidator(_supported_month)
]


def current_month() -> str:
    """Return the active IST calendar month."""
    return datetime.now(IST).strftime("%Y-%m")


def boundary(month: str, step: int = 0) -> date:
    """Return the first day of the calendar month at the given offset."""
    year, number = map(int, month.split("-"))
    shifted_year, shifted_month = divmod(year * 12 + number - 1 + step, 12)
    return date(shifted_year, shifted_month + 1, 1)


def midnight(day: date) -> datetime:
    """Interpret a date as a UTC boundary."""
    return datetime.combine(day, time.min, tzinfo=UTC)


def ist_midnight(day: date) -> datetime:
    """Interpret a calendar date as 00:00 IST, expressed as a UTC instant."""
    return datetime.combine(day, time.min, tzinfo=IST).astimezone(UTC)


def report_dates(start: date | None, end: date | None) -> tuple[date, date]:
    """Validate inclusive IST report dates and cap the number of calendar buckets."""
    if start is None and end is None:
        today = datetime.now(IST).date()
        return boundary(today.strftime("%Y-%m"), -5), today
    if start is None or end is None:
        raise ValidationException("Provide both a start and an end date.")
    if not 1900 <= start.year <= end.year <= 9998 or end < start:
        raise ValidationException("Enter an ordered date range between years 1900 and 9998.")
    if (end.year - start.year) * 12 + end.month - start.month >= 24:
        raise ValidationException("Select at most 24 calendar months.")
    return start, end
