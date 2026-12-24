"""CRUD and retry-safe contribution tracking without posting ledger entries."""

from datetime import UTC, datetime
from decimal import Decimal
from uuid import UUID

from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import ConflictException, NotFoundException
from app.modules.savings_goals.models import SavingsContribution, SavingsGoal
from app.modules.savings_goals.schemas import ContributionInput, GoalInput, GoalView
from app.modules.split_expenses.schemas import money
from app.modules.transactions.financial_totals import ZERO
from app.modules.transactions.postings import lock_owner


def _view(goal: SavingsGoal, total: Decimal) -> GoalView:
    return GoalView(
        id=goal.id, name=goal.name, currency=goal.currency, target_amount=money(goal.target_amount),
        target_date=goal.target_date, contributed=money(total), remaining=money(max(ZERO, goal.target_amount - total)),
        progress_percent=money(total * 100 / goal.target_amount), completed=total >= goal.target_amount,
    )


async def _owned(db: AsyncSession, owner: UUID, goal_id: UUID) -> SavingsGoal:
    goal = await db.scalar(select(SavingsGoal).where(SavingsGoal.id == goal_id, SavingsGoal.user_id == owner))
    if goal is None:
        raise NotFoundException("Savings goal not found.", code="GOAL_NOT_FOUND")
    return goal


async def _total(db: AsyncSession, goal_id: UUID) -> Decimal:
    total = await db.scalar(select(func.sum(SavingsContribution.amount)).where(SavingsContribution.goal_id == goal_id))
    return total or ZERO


class GoalService:
    """Manage independent virtual savings targets."""

    async def list_owned(self, db: AsyncSession, owner: UUID, currency: str | None = None) -> list[GoalView]:
        """Return progress in one grouped query, optionally restricted to the report currency."""
        query = select(SavingsGoal, func.sum(SavingsContribution.amount)).outerjoin(
            SavingsContribution, SavingsContribution.goal_id == SavingsGoal.id,
        ).where(SavingsGoal.user_id == owner).group_by(SavingsGoal.id).order_by(
            SavingsGoal.created_at, SavingsGoal.id,
        )
        if currency is not None:
            query = query.where(SavingsGoal.currency == currency)
        return [_view(goal, total or ZERO) for goal, total in await db.execute(query)]

    async def get(self, db: AsyncSession, owner: UUID, goal_id: UUID) -> GoalView:
        """Read a consistent owned goal and progress."""
        await lock_owner(db, owner, read=True)
        goal = await _owned(db, owner, goal_id)
        return _view(goal, await _total(db, goal.id))

    async def create(self, db: AsyncSession, owner: UUID, currency: str, payload: GoalInput) -> GoalView:
        """Create an empty goal in the selected currency."""
        await lock_owner(db, owner)
        goal = SavingsGoal(user_id=owner, currency=currency, name=payload.name,
                           target_amount=Decimal(payload.target_amount), target_date=payload.target_date)
        db.add(goal)
        await db.flush()
        return _view(goal, ZERO)

    async def update(self, db: AsyncSession, owner: UUID, goal_id: UUID, payload: GoalInput) -> GoalView:
        """Replace target details without modifying existing contributions."""
        await lock_owner(db, owner)
        goal = await _owned(db, owner, goal_id)
        goal.name = payload.name
        goal.target_amount = Decimal(payload.target_amount)
        goal.target_date = payload.target_date
        await db.flush()
        return _view(goal, await _total(db, goal.id))

    async def delete(self, db: AsyncSession, owner: UUID, goal_id: UUID) -> None:
        """Delete a goal and its allocation history without changing cash balances."""
        await lock_owner(db, owner)
        await db.delete(await _owned(db, owner, goal_id))

    async def history(self, db: AsyncSession, owner: UUID, goal_id: UUID) -> list[SavingsContribution]:
        """Return newest-first contributions for an owned goal."""
        await lock_owner(db, owner, read=True)
        await _owned(db, owner, goal_id)
        query = select(SavingsContribution).where(SavingsContribution.goal_id == goal_id).order_by(
            SavingsContribution.created_at.desc(), SavingsContribution.id.desc(),
        )
        return list(await db.scalars(query))

    async def contribute(
        self, db: AsyncSession, owner: UUID, goal_id: UUID, key: str, payload: ContributionInput,
    ) -> SavingsContribution:
        """Record one allocation or replay the original result for the same amount."""
        await lock_owner(db, owner)
        await _owned(db, owner, goal_id)
        amount = Decimal(payload.amount)
        prior = await db.scalar(select(SavingsContribution).where(
            SavingsContribution.goal_id == goal_id, SavingsContribution.request_key == key,
        ))
        if prior is not None:
            if prior.amount != amount:
                raise ConflictException("Contribution key already used.", code="IDEMPOTENCY_CONFLICT")
            return prior
        contribution = SavingsContribution(goal_id=goal_id, request_key=key, amount=amount, created_at=datetime.now(UTC))
        db.add(contribution)
        await db.flush()
        return contribution
