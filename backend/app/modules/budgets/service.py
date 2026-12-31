"""Manage monthly limits against canonical personal expenses."""

from decimal import Decimal
from uuid import UUID

from sqlalchemy import and_, or_, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import ConflictException, NotFoundException
from app.modules.budgets.models import Budget
from app.modules.budgets.schemas import TOTAL_BUDGET_LABEL, BudgetInput, BudgetView
from app.modules.finance_periods import boundary
from app.modules.split_expenses.schemas import money
from app.modules.transactions.financial_totals import ZERO, FinancialMonth, financial_months
from app.modules.transactions.postings import lock_owner


def resolve_effective_budgets(rows: list[Budget], target_month: str) -> list[Budget]:
    """Select active budgets for target_month, preferring exact monthly overrides over latest standing limits."""
    by_key: dict[tuple[str, bool, str], Budget] = {}
    for row in rows:
        key = (row.currency, row.is_total, "" if row.is_total else row.category)
        if not row.is_standing:
            if row.month == target_month:
                by_key[key] = row
        elif row.month <= target_month:
            existing = by_key.get(key)
            if existing is None:
                by_key[key] = row
            elif existing.is_standing and (row.month, row.updated_at, str(row.id)) > (
                existing.month, existing.updated_at, str(existing.id),
            ):
                by_key[key] = row
    return sorted(by_key.values(), key=lambda item: (item.currency, not item.is_total, item.category))


def budget_view(row: Budget, totals: FinancialMonth) -> BudgetView:
    """Compare an exact limit with its category's personal expense (or all expenses for total caps)."""
    spent = sum(totals.spending.values(), ZERO) if row.is_total else totals.spending.get(row.category, ZERO)
    delta = row.limit_amount - spent
    return BudgetView(
        id=row.id, month=row.month, category=row.category, currency=row.currency,
        limit_amount=money(row.limit_amount), threshold_percent=row.threshold_percent, spent=money(spent),
        remaining=money(max(ZERO, delta)), overspent_amount=money(max(ZERO, -delta)),
        utilization_percent=money(spent * 100 / row.limit_amount),
        threshold_reached=row.threshold_percent is not None and spent * 100 >= row.limit_amount * row.threshold_percent,
        overspent=delta < ZERO,
        is_standing=row.is_standing,
        is_total=row.is_total,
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
        """Return active full-month progress, carrying forward standing limits from earlier months."""
        await lock_owner(db, owner, read=True)
        rows = await db.scalars(
            select(Budget).where(
                Budget.user_id == owner,
                or_(Budget.month == month, and_(Budget.is_standing.is_(True), Budget.month <= month)),
            )
        )
        budgets = resolve_effective_budgets(list(rows), month)
        totals = {currency: await _totals(db, owner, month, currency) for currency in {row.currency for row in budgets}}
        return [budget_view(row, totals[row.currency]) for row in budgets]

    async def report(
        self, db: AsyncSession, owner: UUID, currency: str, totals: dict[str, FinancialMonth],
    ) -> list[BudgetView]:
        """Compare effective monthly and standing limits with actual spending inside the report window."""
        if not totals:
            return []
        max_month = max(totals)
        rows = list(await db.scalars(
            select(Budget).where(
                Budget.user_id == owner,
                Budget.currency == currency,
                or_(Budget.month.in_(totals), and_(Budget.is_standing.is_(True), Budget.month <= max_month)),
            )
        ))
        views: list[BudgetView] = []
        for month in sorted(totals):
            for row in resolve_effective_budgets(rows, month):
                views.append(budget_view(row, totals[month]))
        return views

    async def get(self, db: AsyncSession, owner: UUID, budget_id: UUID) -> BudgetView:
        """Read a single owned budget and full-month progress."""
        await lock_owner(db, owner, read=True)
        row = await _owned(db, owner, budget_id)
        return budget_view(row, await _totals(db, owner, row.month, row.currency))

    async def create(self, db: AsyncSession, owner: UUID, currency: str, payload: BudgetInput) -> BudgetView:
        """Create a monthly or standing limit in the user's current currency."""
        await lock_owner(db, owner)
        return await self._save(db, owner, Budget(user_id=owner, currency=currency), payload)

    async def update(self, db: AsyncSession, owner: UUID, budget_id: UUID, payload: BudgetInput) -> BudgetView:
        """Replace a limit in place without changing its currency."""
        await lock_owner(db, owner)
        return await self._save(db, owner, await _owned(db, owner, budget_id), payload)

    async def _save(self, db: AsyncSession, owner: UUID, row: Budget, payload: BudgetInput) -> BudgetView:
        category = TOTAL_BUDGET_LABEL if payload.is_total else payload.category
        duplicate = await db.scalar(select(Budget.id).where(
            Budget.user_id == owner, Budget.month == payload.month, Budget.currency == row.currency,
            Budget.category == category,
        ))
        if duplicate is not None and duplicate != row.id:
            raise ConflictException("A budget already exists for this category and month.", code="BUDGET_EXISTS")
        if payload.is_standing:
            standing_filters = [
                Budget.user_id == owner,
                Budget.currency == row.currency,
                Budget.is_standing.is_(True),
                Budget.is_total.is_(payload.is_total),
            ]
            if not payload.is_total:
                standing_filters.append(Budget.category == category)
            standing_duplicate = await db.scalar(select(Budget.id).where(*standing_filters))
            if standing_duplicate is not None and standing_duplicate != row.id:
                raise ConflictException("A standing budget already exists for this scope.", code="BUDGET_EXISTS")
        row.month = payload.month
        row.category = category
        row.limit_amount = Decimal(payload.limit_amount)
        row.threshold_percent = payload.threshold_percent
        row.is_standing = payload.is_standing
        row.is_total = payload.is_total
        db.add(row)
        await db.flush()
        return budget_view(row, await _totals(db, owner, row.month, row.currency))

    async def delete(self, db: AsyncSession, owner: UUID, budget_id: UUID) -> None:
        """Delete only the limit, not any expense."""
        await lock_owner(db, owner)
        await db.delete(await _owned(db, owner, budget_id))
