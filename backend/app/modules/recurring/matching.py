"""Conservative matching against expected periods, never against amount alone."""

import re
from dataclasses import dataclass
from datetime import UTC, date, timedelta
from decimal import Decimal
from uuid import UUID

from sqlalchemy import and_, case, or_, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import ConflictException
from app.modules.accounts.models import Account
from app.modules.finance_periods import IST, ist_midnight
from app.modules.ingestion.contracts import NormalizedTransaction
from app.modules.recurring.models import Occurrence, Schedule
from app.modules.recurring.processing import ensure_date, schedules_for
from app.modules.transactions.models import Transaction
from app.modules.transactions.schemas import Draft


@dataclass
class Match:
    """Expected occurrence and any compatible existing payment."""

    occurrence: Occurrence
    posting: Transaction | None
    strong: bool


def merchant(value: str | None) -> str:
    """Compare names without case or punctuation differences."""
    return re.sub(r"[\W_]+", "", (value or "").casefold())


def same_payment(row: Occurrence, draft: Draft | Transaction) -> bool:
    """Compare core payment facts without relying on a description or date."""
    detail = row.snapshot
    return (str(draft.account_id), draft.currency, draft.transaction_type, Decimal(draft.amount)) == (
        detail["account_id"], detail["currency"], detail["transaction_type"], Decimal(detail["amount"]),
    )


async def guard_payment_edit(db: AsyncSession, posting: Transaction, draft: Draft) -> None:
    """Prevent a financial edit from invalidating a confirmed recurring payment."""
    if posting.account_id == draft.account_id and posting.amount == Decimal(draft.amount):
        return
    occurrence = await db.scalar(select(Occurrence).where(
        Occurrence.user_id == posting.user_id, Occurrence.transaction_id == posting.id,
    ))
    if occurrence is not None and not same_payment(occurrence, draft):
        raise ConflictException(
            "Void this payment before recording a different amount or account.",
            code="RECURRING_PAYMENT_LOCKED",
        )


async def _nearby(
    db: AsyncSession, owner: UUID, day: date, *, generate: bool,
) -> list[tuple[Occurrence, Transaction | None]]:
    if not 1900 <= day.year <= 9998:
        return []
    dates = [day + timedelta(days=offset) for offset in (-1, 0, 1)]
    if generate:
        schedules = await schedules_for(db, owner)
        for target in dates:
            await ensure_date(db, owner, schedules, target)
    query = select(Occurrence, Transaction).join(Schedule, Schedule.id == Occurrence.schedule_id).outerjoin(
        Transaction, and_(Transaction.id == Occurrence.transaction_id, Transaction.voided_at.is_(None)),
    ).where(Occurrence.user_id == owner, or_(
        and_(Schedule.status == "ACTIVE", Occurrence.due_date.between(dates[0], dates[-1])),
        and_(Transaction.transaction_date >= ist_midnight(day),
             Transaction.transaction_date < ist_midnight(day + timedelta(days=1))),
    )).order_by(Occurrence.due_date, Occurrence.id)
    return [(row, posting) for row, posting in await db.execute(query)
            if posting is None or day in (row.due_date, actual_day(posting))]


async def draft_matches(db: AsyncSession, owner: UUID, draft: Draft) -> list[Match]:
    """Find exact manual matches and nearby already-confirmed duplicates."""
    label = merchant(draft.description)
    if not label or draft.transaction_type == "TRANSFER":
        return []
    day = draft.transaction_date.astimezone(IST).date()
    return [
        Match(row, posting, row.due_date == day)
        for row, posting in await _nearby(db, owner, day, generate=True)
        if same_payment(row, draft) and label == merchant(row.snapshot["name"])
        and (posting is None or same_payment(row, posting))
    ]


async def import_matches(
    db: AsyncSession, owner: UUID, facts: NormalizedTransaction, *, generate: bool = True,
) -> list[Match]:
    """Require known payment facts and independent account or merchant corroboration."""
    if not facts.timestamp or facts.kind != "payment" or facts.direction is None:
        return []
    day = facts.timestamp.astimezone(IST).date()
    kind = "INCOME" if facts.direction == "credit" else "EXPENSE"
    rows = await _nearby(db, owner, day, generate=generate)
    relevant = [(row, posting) for row, posting in rows
                if (row.snapshot["currency"], row.snapshot["transaction_type"], Decimal(row.snapshot["amount"]))
                == (facts.currency, kind, facts.amount)]
    account_ids = {UUID(row.snapshot["account_id"]) for row, _ in relevant}
    accounts = dict((await db.execute(select(Account.id, Account.account_number_suffix).where(
        Account.user_id == owner, Account.id.in_(account_ids),
    ))).all()) if account_ids else {}
    matches = []
    for row, posting in relevant:
        suffix = accounts.get(UUID(row.snapshot["account_id"]))
        if suffix and facts.account_reference and suffix != facts.account_reference:
            continue
        same_account = bool(suffix and suffix == facts.account_reference)
        label = merchant(facts.merchant)
        same_name = bool(label and label == merchant(row.snapshot["name"]))
        if (same_account or same_name) and (posting is None or same_payment(row, posting)):
            matches.append(Match(row, posting, same_account and same_name and row.due_date == day))
    return matches


async def attachable(db: AsyncSession, row: Occurrence, payment_date: date | None = None) -> list[Transaction]:
    """Prefer nearby unassigned payments without hiding a late payment."""
    snapshot = row.snapshot
    day = payment_date or row.due_date
    exact_date = and_(Transaction.transaction_date >= ist_midnight(day),
                      Transaction.transaction_date < ist_midnight(day + timedelta(days=1)))
    nearby = and_(Transaction.transaction_date >= ist_midnight(day - timedelta(days=7)),
                  Transaction.transaction_date < ist_midnight(day + timedelta(days=8)))
    query = select(Transaction).outerjoin(Occurrence, Occurrence.transaction_id == Transaction.id).where(
        Transaction.user_id == row.user_id, Transaction.account_id == UUID(snapshot["account_id"]),
        Transaction.currency == snapshot["currency"], Transaction.transaction_type == snapshot["transaction_type"],
        Transaction.amount == Decimal(snapshot["amount"]), Transaction.voided_at.is_(None),
        Occurrence.id.is_(None),
    ).order_by(case((exact_date, 0), (nearby, 1), else_=2),
               Transaction.transaction_date.desc(), Transaction.id).limit(25)
    return list(await db.scalars(query))


def link(row: Occurrence, posting: Transaction) -> None:
    """Associate one expected payment with the real canonical posting."""
    row.transaction_id = posting.id
    row.last_error = row.last_error_detail = None


def actual_day(posting: Transaction) -> date:
    """Normalize old naive date values in test databases."""
    return posting.transaction_date.replace(tzinfo=posting.transaction_date.tzinfo or UTC).astimezone(IST).date()
