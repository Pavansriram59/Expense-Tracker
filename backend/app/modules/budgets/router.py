"""Authenticated monthly budget management."""

from uuid import UUID

from fastapi import APIRouter, Response

from app.modules.accounts.router import Database, Owner
from app.modules.budgets.schemas import BudgetInput, BudgetView
from app.modules.budgets.service import BudgetService
from app.modules.finance_periods import Month, current_month

router = APIRouter()
service = BudgetService()


@router.get("/status")
async def get_budgets_status() -> dict[str, str | bool]:
    """Confirm budget module availability."""
    return {"module": "budgets", "status": "active", "ready": True}


@router.get("")
async def list_budgets(owner: Owner, db: Database, month: Month | None = None) -> list[BudgetView]:
    """List limits and current progress for an IST calendar month."""
    return await service.list_owned(db, owner.id, month or current_month())


@router.post("", status_code=201)
async def create_budget(payload: BudgetInput, owner: Owner, db: Database) -> BudgetView:
    """Create an owned spending limit."""
    return await service.create(db, owner.id, owner.base_currency, payload)


@router.get("/{budget_id}")
async def get_budget(budget_id: UUID, owner: Owner, db: Database) -> BudgetView:
    """Read one owned budget."""
    return await service.get(db, owner.id, budget_id)


@router.put("/{budget_id}")
async def update_budget(budget_id: UUID, payload: BudgetInput, owner: Owner, db: Database) -> BudgetView:
    """Replace a monthly spending limit."""
    return await service.update(db, owner.id, budget_id, payload)


@router.delete("/{budget_id}", status_code=204)
async def delete_budget(budget_id: UUID, owner: Owner, db: Database) -> Response:
    """Delete a spending limit."""
    await service.delete(db, owner.id, budget_id)
    return Response(status_code=204)
