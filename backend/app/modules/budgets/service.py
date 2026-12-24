"""Manage monthly limits against canonical personal expenses."""

from decimal import Decimal
from uuid import UUID

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import ConflictException, NotFoundException
from app.modules.budgets.models import Budget
from app.modules.budgets.schemas import BudgetInput, BudgetView
from app.modules.finance_periods import boundary
from app.modules.split_expenses.schemas import money
from app.modules.transactions.financial_totals import ZERO, FinancialMonth, financial_months
from app.modules.transactions.postings import lock_owner


def budget_view(row: Budget, totals: FinancialMonth) -> BudgetView:
    """Compare an exact limit with its category's personal expense."""
    spent = totals.spending.get(row.category, ZERO)
    delta = row.limit_amount - spent
    return BudgetView(
        id=row.id, month=row.month, category=row.category, currency=row.currency,
        limit_amount=money(row.limit_amount), threshold_percent=row.threshold_percent, spent=money(spent),
        remaining=money(max(ZERO, delta)), overspent_amount=money(max(ZERO, -delta)),
        utilization_percent=money(spent * 100 / row.limit_amount),
        threshold_reached=row.threshold_percent is not None and spent * 100 >= row.limit_amount * row.threshold_percent,
        overspent=delta < ZERO,
    )


async def _owned(db: AsyncSession, owner: UUID, budget_id: UUID) -> Budget:
    row = await db.scalar(select(Budget).where(Budget.id == budget_id, Budget.user_id == owner))
    if row is None:
        raise NotFoundException("Budget not found.", code="BUDGET_NOT_FOUND")
    return row


async def _totals(db: AsyncSession, owner: UUID, month: str, currency: str) -> FinancialMonth:
    result = await financial_months(db, owner, currency, boundary(month), boundary(month, 1))
    return result[month]


class BudgetService:
    """Provide owned budgets and consistent progress snapshots."""

    async def list_owned(self, db: AsyncSession, owner: UUID, month: str) -> list[BudgetView]:
        """Return full-month progress, querying spending once per budget currency."""
        await lock_owner(db, owner, read=True)
        rows = await db.scalars(select(Budget).where(Budget.user_id == owner, Budget.month == month)
                                .order_by(Budget.currency, Budget.category))
        budgets = list(rows)
        totals = {currency: await _totals(db, owner, month, currency) for currency in {row.currency for row in budgets}}
        return [budget_view(row, totals[row.currency]) for row in budgets]

    async def report(
        self, db: AsyncSession, owner: UUID, currency: str, totals: dict[str, FinancialMonth],
    ) -> list[BudgetView]:
        """Compare overlapping monthly limits with actual spending inside the report window."""
        rows = await db.scalars(select(Budget).where(
            Budget.user_id == owner, Budget.currency == currency, Budget.month.in_(totals),
        ).order_by(Budget.month, Budget.category))
        return [budget_view(row, totals[row.month]) for row in rows]

    async def get(self, db: AsyncSession, owner: UUID, budget_id: UUID) -> BudgetView:
        """Read a single owned budget and full-month progress."""
        await lock_owner(db, owner, read=True)
        row = await _owned(db, owner, budget_id)
        return budget_view(row, await _totals(db, owner, row.month, row.currency))

    async def create(self, db: AsyncSession, owner: UUID, currency: str, payload: BudgetInput) -> BudgetView:
        """Create a monthly limit in the user's current currency."""
        await lock_owner(db, owner)
        return await self._save(db, owner, Budget(user_id=owner, currency=currency), payload)

    async def update(self, db: AsyncSession, owner: UUID, budget_id: UUID, payload: BudgetInput) -> BudgetView:
        """Replace a limit without changing its currency."""
        await lock_owner(db, owner)
        return await self._save(db, owner, await _owned(db, owner, budget_id), payload)

    async def _save(self, db: AsyncSession, owner: UUID, row: Budget, payload: BudgetInput) -> BudgetView:
        duplicate = await db.scalar(select(Budget.id).where(
            Budget.user_id == owner, Budget.month == payload.month, Budget.currency == row.currency,
            Budget.category == payload.category,
        ))
        if duplicate is not None and duplicate != row.id:
            raise ConflictException("A budget already exists for this category and month.", code="BUDGET_EXISTS")
        row.month = payload.month
        row.category = payload.category
        row.limit_amount = Decimal(payload.limit_amount)
        row.threshold_percent = payload.threshold_percent
        db.add(row)
        await db.flush()
        return budget_view(row, await _totals(db, owner, row.month, row.currency))

    async def delete(self, db: AsyncSession, owner: UUID, budget_id: UUID) -> None:
        """Delete only the limit, not any expense."""
        await lock_owner(db, owner)
        await db.delete(await _owned(db, owner, budget_id))
