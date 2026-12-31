"""IST calendar rules with stable monthly and leap-year anchors."""

from calendar import monthrange
from datetime import date, datetime, timedelta

from app.modules.finance_periods import IST


def today_ist() -> date:
    """Return the service's current IST business date."""
    return datetime.now(IST).date()


def next_date(anchor: date, frequency: str, floor: date) -> date:
    """Return the first anchored occurrence on or after the floor."""
    if floor <= anchor:
        return anchor
    if frequency in ("DAILY", "WEEKLY"):
        period = 1 if frequency == "DAILY" else 7
        steps = ((floor - anchor).days + period - 1) // period
        return anchor + timedelta(days=steps * period)
    stride = 1 if frequency == "MONTHLY" else 12
    first = anchor.year * 12 + anchor.month - 1
    elapsed = (floor.year * 12 + floor.month - 1) - first
    slot = first + (elapsed // stride) * stride
    candidate = _clamped(slot, anchor.day)
    return candidate if candidate >= floor else _clamped(slot + stride, anchor.day)


def _clamped(slot: int, day: int) -> date:
    year, month = divmod(slot, 12)
    month += 1
    return date(year, month, min(day, monthrange(year, month)[1]))
