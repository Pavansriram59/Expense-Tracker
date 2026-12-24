"""Authenticated manual entry into the pending review queue."""

from decimal import Decimal
from typing import Literal
from uuid import UUID

from fastapi import APIRouter, Depends
from pydantic import BaseModel, ConfigDict
from sqlalchemy.ext.asyncio import AsyncSession

from app.api.deps import get_current_user
from app.db.session import get_db
from app.modules.users.models import User

from .contracts import Facts, Reference, SourceMetadata
from .repository import CandidateRepository
from .service import ingest, manual

router = APIRouter(prefix="/transaction-candidates", tags=["ingestion"])


class ManualDelivery(BaseModel):
    """Structured manual entry with a stable client identifier."""

    model_config = ConfigDict(extra="forbid")
    delivery_id: Reference
    facts: Facts


class PendingReceipt(BaseModel):
    """Identifier of the pending entry."""

    candidate_id: UUID
    status: Literal["pending_review"] = "pending_review"


@router.post("/manual")
async def stage_manual(
    delivery: ManualDelivery,
    user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> PendingReceipt:
    """Stage a user-entered observation for explicit review."""
    metadata = SourceMetadata(namespace="manual", delivery_id=delivery.delivery_id)
    candidate_id = await ingest(
        user.id, manual, (delivery.facts, Decimal(1)), metadata, CandidateRepository(db)
    )
    return PendingReceipt(candidate_id=candidate_id)
