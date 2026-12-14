"""Aggregate confirmed payments and authoritative account balances."""

from collections import defaultdict
from datetime import UTC, datetime
from decimal import Decimal
from uuid import UUID

from sqlalchemy import case, func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.modules.accounts.models import Account
from app.modules.analytics.schemas import DashboardView, MonthTotals, SpendingCategory
from app.modules.ingestion.repository import PendingCandidate
from app.modules.split_expenses.models import SplitBill
from app.modules.split_expenses.queries import receivables
from app.modules.transactions.models import Transaction
from app.modules.transactions.postings import lock_owner
from app.modules.transactions.queries import sources_for
from app.modules.transactions.schemas import TransactionView


def _boundary(month: str, step: int) -> datetime:
    year, number = map(int, month.split("-"))
    shifted_year, shifted_month = divmod(year * 12 + number - 1 + step, 12)
    return datetime(shifted_year, shifted_month + 1, 1, tzinfo=UTC)


async def _monthly(
    db: AsyncSession, owner: UUID, currency: str, month: str,
) -> tuple[list[MonthTotals], list[SpendingCategory]]:
    row = Transaction
    boundaries = [_boundary(month, index) for index in range(-5, 2)]
    labels = [date.strftime("%Y-%m") for date in boundaries[:-1]]
    bucket = case(
        *((row.transaction_date < end, label) for end, label in zip(boundaries[1:], labels, strict=True))
    )
    category = case((row.transaction_date >= boundaries[-2], row.category))
    amount = func.coalesce(SplitBill.personal_amount, row.amount)
    query = select(bucket, row.transaction_type, category, func.sum(amount)).outerjoin(
        SplitBill, (SplitBill.transaction_id == row.id) & (SplitBill.user_id == owner),
    ).where(
        row.user_id == owner, row.currency == currency, row.voided_at.is_(None),
        row.transaction_type.in_(("INCOME", "EXPENSE")),
        row.transaction_date >= boundaries[0], row.transaction_date < boundaries[-1],
    ).group_by(bucket, row.transaction_type, category)
    totals: defaultdict[tuple[str, str], Decimal] = defaultdict(Decimal)
    spending: defaultdict[str, Decimal] = defaultdict(Decimal)
    for label, kind, name, amount in await db.execute(query):
        totals[label, kind] += amount
        if label == month and kind == "EXPENSE":
            spending[name or "Uncategorized"] += amount
    trend = [
        MonthTotals(month=label, income=f"{totals[label, 'INCOME']:.2f}", expenses=f"{totals[label, 'EXPENSE']:.2f}")
        for label in labels
    ]
    categories = [
        SpendingCategory(name=name, amount=f"{amount:.2f}")
        for name, amount in sorted(spending.items(), key=lambda item: (-item[1], item[0]))
    ]
    return trend, categories


async def _recent(db: AsyncSession, owner: UUID, currency: str) -> list[TransactionView]:
    row = Transaction
    recent = list(await db.scalars(
        select(row).where(row.user_id == owner, row.currency == currency, row.voided_at.is_(None))
        .order_by(row.transaction_date.desc(), row.id.desc()).limit(5)
    ))
    sources = await sources_for(db, owner, [entry.id for entry in recent])
    return [
        TransactionView.model_validate(entry).model_copy(update={"sources": sources.get(entry.id, [])})
        for entry in recent
    ]


class AnalyticsService:
    """Serve owner-scoped financial aggregations."""

    async def dashboard(self, db: AsyncSession, owner: UUID, currency: str, month: str) -> DashboardView:
        """Return a fixed-point snapshot for one owner and their base currency."""
        await lock_owner(db, owner, read=True)
        outstanding = await receivables(db, owner)
        owed = sum((amounts.get(currency, Decimal(0)) for amounts in outstanding.values()), Decimal(0))
        balance = await db.scalar(select(func.sum(Account.current_balance)).where(
            Account.user_id == owner, Account.currency == currency,
        ))
        pending = await db.scalar(select(func.count()).select_from(PendingCandidate).where(
            PendingCandidate.owner_id == owner, PendingCandidate.status == "PENDING",
        ))
        trend, categories = await _monthly(db, owner, currency, month)
        selected = trend[-1]
        savings = Decimal(selected.income) - Decimal(selected.expenses)
        return DashboardView(
            **selected.model_dump(), currency=currency, total_balance=f"{balance or Decimal(0):.2f}",
            savings=f"{savings:.2f}", receivables=f"{owed:.2f}", categories=categories, trend=trend,
            recent_transactions=await _recent(db, owner, currency), pending_count=pending or 0,
        )
