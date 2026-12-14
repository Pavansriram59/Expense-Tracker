"""Receipt history, collection and compensation endpoints."""

from uuid import UUID

from fastapi import APIRouter

from app.modules.accounts.router import Database, Owner
from app.modules.settlements.models import Settlement
from app.modules.settlements.schemas import CashEventView, Receipt, RequestKey
from app.modules.settlements.service import SettlementService

router = APIRouter()
service = SettlementService()


@router.get("/status")
async def get_settlements_status() -> dict[str, str | bool]:
    """Report module readiness."""
    return {"module": "settlements", "status": "active", "ready": True}


@router.get("", response_model=list[CashEventView])
async def history(owner: Owner, db: Database) -> list[Settlement]:
    """List immutable cash events for the current owner."""
    return await service.list_owned(db, owner.id)


@router.post("", status_code=201, response_model=CashEventView)
async def receive(payload: Receipt, key: RequestKey, owner: Owner, db: Database) -> Settlement:
    """Collect part or all of a friend allocation."""
    return await service.receive(db, owner.id, key, payload)


@router.post("/{event_id}/reverse", status_code=201, response_model=CashEventView)
async def reverse(event_id: UUID, owner: Owner, db: Database) -> Settlement:
    """Compensate a receipt without deleting history."""
    return await service.reverse(db, owner.id, event_id)
