"""Read exact income and personal spending from the canonical ledger only."""

from collections import defaultdict
from dataclasses import dataclass, field
from datetime import date
from decimal import Decimal
from uuid import UUID

from sqlalchemy import case, func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.modules.finance_periods import boundary, ist_midnight
from app.modules.split_expenses.models import SplitBill
from app.modules.transactions.models import Transaction

ZERO = Decimal("0.00")


@dataclass
class FinancialMonth:
    """One IST month's flows, retaining raw historical labels for budgets."""

    month: str
    income: Decimal = ZERO
    spending: dict[str | None, Decimal] = field(default_factory=dict)

    @property
    def expenses(self) -> Decimal:
        """Return total confirmed personal expense for this bucket."""
        return sum(self.spending.values(), ZERO)


async def financial_months(
    db: AsyncSession, owner: UUID, currency: str, start: date, stop: date,
) -> dict[str, FinancialMonth]:
    """Aggregate a half-open IST interval without joining source or cash-event rows."""
    buckets = {}
    cursor = start.replace(day=1)
    while cursor < stop:
        label = cursor.strftime("%Y-%m")
        cursor = boundary(label, 1)
        buckets[label] = cursor
    row = Transaction
    month = case(*((row.transaction_date < ist_midnight(end), label) for label, end in buckets.items()))
    category = case((row.transaction_type == "EXPENSE", row.category))
    amount = func.coalesce(SplitBill.personal_amount, row.amount)
    query = select(month, row.transaction_type, category, func.sum(amount)).outerjoin(
        SplitBill, (SplitBill.transaction_id == row.id) & (SplitBill.user_id == owner),
    ).where(
        row.user_id == owner, row.currency == currency, row.voided_at.is_(None),
        row.transaction_type.in_(("INCOME", "EXPENSE")),
        row.transaction_date >= ist_midnight(start), row.transaction_date < ist_midnight(stop),
    ).group_by(month, row.transaction_type, category)
    totals = {label: FinancialMonth(label) for label in buckets}
    for label, kind, name, total in await db.execute(query):
        if kind == "INCOME":
            totals[label].income = total
        else:
            totals[label].spending[name] = total
    return totals


def spending_categories(months: list[FinancialMonth]) -> list[tuple[str, Decimal]]:
    """Merge buckets for presentation, omitting categories with no net spending."""
    totals: defaultdict[str, Decimal] = defaultdict(Decimal)
    for month in months:
        for name, amount in month.spending.items():
            totals[name or "Uncategorized"] += amount
    return sorted(
        ((name, total) for name, total in totals.items() if total > ZERO),
        key=lambda item: (-item[1], item[0]),
    )
