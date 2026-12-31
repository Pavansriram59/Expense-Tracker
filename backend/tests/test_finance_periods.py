"""Unit and SQLite integration tests for IST budget and analytics period boundaries."""

from datetime import UTC, date, datetime
from decimal import Decimal
from uuid import uuid4

import pytest
from sqlalchemy.ext.asyncio import AsyncSession

from app.modules.accounts.models import Account
from app.modules.finance_periods import IST, current_month, ist_midnight, report_dates
from app.modules.transactions.financial_totals import financial_months
from app.modules.transactions.models import Transaction
from app.modules.users.models import User


class _FrozenDateTime(datetime):
    """Freeze datetime.now(tz) cleanly without altering datetime arithmetic."""

    _instant = datetime(2026, 12, 31, 18, 30, 0, tzinfo=UTC)

    @classmethod
    def now(cls, tz=None):  # type: ignore[override]
        return cls._instant.astimezone(tz) if tz is not None else cls._instant.replace(tzinfo=None)


def test_ist_midnight_converts_to_previous_day_1830_utc() -> None:
    """00:00 IST on Feb 1 corresponds to 2026-01-31T18:30:00Z."""
    boundary = ist_midnight(date(2026, 2, 1))
    assert boundary == datetime(2026, 1, 31, 18, 30, 0, tzinfo=UTC)
    assert boundary.tzinfo == UTC
    assert IST.utcoffset(boundary) is not None


def test_current_month_and_default_report_dates_roll_over_at_ist_midnight(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """18:29:59Z stays in December IST; 18:30:00Z rolls into January IST."""
    import app.modules.finance_periods as periods

    _FrozenDateTime._instant = datetime(2026, 12, 31, 18, 29, 59, tzinfo=UTC)
    monkeypatch.setattr(periods, "datetime", _FrozenDateTime)
    assert current_month() == "2026-12"
    assert report_dates(None, None) == (date(2026, 7, 1), date(2026, 12, 31))

    _FrozenDateTime._instant = datetime(2026, 12, 31, 18, 30, 0, tzinfo=UTC)
    assert current_month() == "2027-01"
    assert report_dates(None, None) == (date(2026, 8, 1), date(2027, 1, 1))


def test_gmail_day_epoch_and_recurring_today_use_ist(monkeypatch: pytest.MonkeyPatch) -> None:
    """Gmail query epochs and recurring current business date align on IST midnight."""
    import app.modules.recurring.calendar as recurring_calendar
    from app.modules.ingestion.gmail_api import day_epoch

    assert day_epoch(date(2026, 2, 1)) == int(datetime(2026, 1, 31, 18, 30, 0, tzinfo=UTC).timestamp())
    _FrozenDateTime._instant = datetime(2026, 12, 31, 18, 30, 0, tzinfo=UTC)
    monkeypatch.setattr(recurring_calendar, "datetime", _FrozenDateTime)
    assert recurring_calendar.today_ist() == date(2027, 1, 1)


@pytest.mark.asyncio
async def test_financial_months_buckets_by_ist_calendar_boundaries(db_session: AsyncSession) -> None:
    """Transactions between 18:30Z and 23:59Z belong to the next IST day and month."""
    owner_id = uuid4()
    account_id = uuid4()
    db_session.add(
        User(
            id=owner_id,
            full_name="IST Boundary User",
            email=f"ist-{owner_id.hex[:8]}@example.com",
            hashed_password="not-used-in-test",
            base_currency="INR",
        )
    )
    await db_session.flush()
    db_session.add(
        Account(
            id=account_id,
            user_id=owner_id,
            name="Primary Bank",
            account_type="BANK",
            currency="INR",
            opening_balance=Decimal("1000.00"),
            current_balance=Decimal("1000.00"),
        )
    )
    await db_session.flush()
    db_session.add_all(
        [
            Transaction(
                id=uuid4(),
                user_id=owner_id,
                account_id=account_id,
                transaction_type="EXPENSE",
                amount=Decimal("42.00"),
                original_amount=Decimal("42.00"),
                currency="INR",
                # 2026-01-31 23:59:59 IST -> belongs to January IST.
                transaction_date=datetime(2026, 1, 31, 18, 29, 59, tzinfo=UTC),
                category="Food",
                version=1,
            ),
            Transaction(
                id=uuid4(),
                user_id=owner_id,
                account_id=account_id,
                transaction_type="EXPENSE",
                amount=Decimal("100.00"),
                original_amount=Decimal("100.00"),
                currency="INR",
                # 2026-02-01 00:00:00 IST -> belongs to February IST.
                transaction_date=datetime(2026, 1, 31, 18, 30, 0, tzinfo=UTC),
                category="Food",
                version=1,
            ),
            Transaction(
                id=uuid4(),
                user_id=owner_id,
                account_id=account_id,
                transaction_type="INCOME",
                amount=Decimal("300.00"),
                original_amount=Decimal("300.00"),
                currency="INR",
                # 2026-02-01 05:29:59 IST -> belongs to February IST.
                transaction_date=datetime(2026, 1, 31, 23, 59, 59, tzinfo=UTC),
                version=1,
            ),
            Transaction(
                id=uuid4(),
                user_id=owner_id,
                account_id=account_id,
                transaction_type="EXPENSE",
                amount=Decimal("75.00"),
                original_amount=Decimal("75.00"),
                currency="INR",
                # 2026-03-01 00:00:00 IST -> excluded from Feb end boundary.
                transaction_date=datetime(2026, 2, 28, 18, 30, 0, tzinfo=UTC),
                category="Travel",
                version=1,
            ),
        ]
    )
    await db_session.flush()

    totals = await financial_months(
        db_session, owner_id, "INR", date(2026, 1, 1), date(2026, 3, 1),
    )
    assert totals["2026-01"].expenses == Decimal("42.00")
    assert totals["2026-01"].income == Decimal("0.00")
    assert totals["2026-02"].expenses == Decimal("100.00")
    assert totals["2026-02"].income == Decimal("300.00")

    single_day = await financial_months(
        db_session, owner_id, "INR", date(2026, 2, 1), date(2026, 2, 2),
    )
    assert single_day["2026-02"].expenses == Decimal("100.00")
    assert single_day["2026-02"].income == Decimal("300.00")
