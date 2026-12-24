"""Authenticated savings goal and contribution endpoints."""

from uuid import UUID

from fastapi import APIRouter, Response

from app.modules.accounts.router import Database, Owner
from app.modules.savings_goals.models import SavingsContribution
from app.modules.savings_goals.schemas import ContributionInput, ContributionView, GoalInput, GoalView
from app.modules.savings_goals.service import GoalService
from app.modules.settlements.schemas import RequestKey

router = APIRouter()
service = GoalService()


@router.get("")
async def list_goals(owner: Owner, db: Database) -> list[GoalView]:
    """List savings targets and their current progress."""
    return await service.list_owned(db, owner.id)


@router.post("", status_code=201)
async def create_goal(payload: GoalInput, owner: Owner, db: Database) -> GoalView:
    """Create a new owned savings target."""
    return await service.create(db, owner.id, owner.base_currency, payload)


@router.get("/{goal_id}")
async def get_goal(goal_id: UUID, owner: Owner, db: Database) -> GoalView:
    """Read a single savings target."""
    return await service.get(db, owner.id, goal_id)


@router.put("/{goal_id}")
async def update_goal(goal_id: UUID, payload: GoalInput, owner: Owner, db: Database) -> GoalView:
    """Replace editable goal details."""
    return await service.update(db, owner.id, goal_id, payload)


@router.delete("/{goal_id}", status_code=204)
async def delete_goal(goal_id: UUID, owner: Owner, db: Database) -> Response:
    """Delete an owned goal and its virtual allocation history."""
    await service.delete(db, owner.id, goal_id)
    return Response(status_code=204)


@router.get("/{goal_id}/contributions", response_model=list[ContributionView])
async def contribution_history(goal_id: UUID, owner: Owner, db: Database) -> list[SavingsContribution]:
    """List previously recorded allocations."""
    return await service.history(db, owner.id, goal_id)


@router.post("/{goal_id}/contributions", status_code=201, response_model=ContributionView)
async def contribute(
    goal_id: UUID, payload: ContributionInput, key: RequestKey, owner: Owner, db: Database,
) -> SavingsContribution:
    """Record an idempotent contribution."""
    return await service.contribute(db, owner.id, goal_id, key, payload)
