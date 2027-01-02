"""Authenticated ledger and candidate HTTP routes."""

from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, Depends, Header, Query
from sqlalchemy.ext.asyncio import AsyncSession

from app.api.deps import get_current_user
from app.core.exceptions import ValidationException
from app.db.session import get_db
from app.modules.transactions import queries, review
from app.modules.transactions.schemas import (
    CandidateCreate,
    CandidateMatch,
    CandidateStatus,
    CandidateView,
    Decision,
    Draft,
    Page,
    RevisionDraft,
    TransactionFilters,
    TransactionView,
)
from app.modules.transactions.service import TransactionService
from app.modules.users.models import User

router = APIRouter()
review_router = APIRouter(prefix="/transaction-candidates", tags=["ingestion"])
transfer_router = APIRouter()
service = TransactionService()
Owner = Annotated[User, Depends(get_current_user)]
Database = Annotated[AsyncSession, Depends(get_db)]
Key = Annotated[
    str, Header(alias="Idempotency-Key", pattern=r"^[A-Za-z0-9_.:-]{1,128}$")
]
OptionalKey = Annotated[
    str | None, Header(alias="Idempotency-Key", pattern=r"^[A-Za-z0-9_.:-]{1,128}$")
]


@router.get("/status")
async def get_transactions_status() -> dict[str, str | bool]:
    """Confirm module availability."""
    return {"module": "transactions", "status": "active", "ready": True}


@router.get("")
async def list_transactions(
    owner: Owner,
    db: Database,
    filters: Annotated[TransactionFilters, Query()],
) -> Page[TransactionView]:
    """Read one owner-scoped filtered page."""
    return await queries.list_transactions(db, owner.id, filters)


@router.post("", status_code=201)
async def create(draft: Draft, key: Key, owner: Owner, db: Database, allow_separate: bool = False) -> TransactionView:
    """Post a manual income or expense once."""
    if draft.transaction_type == "TRANSFER":
        raise ValidationException("Use the transfer endpoint for transfers.")
    return await service.create(db, owner.id, draft, key, allow_separate=allow_separate)


@transfer_router.post("/transfer", status_code=201)
async def transfer(
    draft: Draft, key: Key, owner: Owner, db: Database
) -> TransactionView:
    """Move funds between accounts without recording income or expense."""
    if draft.transaction_type != "TRANSFER":
        raise ValidationException("A transfer draft is required.")
    return await service.create(db, owner.id, draft, key)


@router.get("/{transaction_id}")
async def detail(transaction_id: UUID, owner: Owner, db: Database) -> TransactionView:
    """Retrieve the posting and its audit/provenance."""
    return await queries.transaction_view(
        db, await queries.owned_transaction(db, owner.id, transaction_id)
    )


@router.patch("/{transaction_id}")
async def edit(
    transaction_id: UUID,
    payload: RevisionDraft,
    owner: Owner,
    db: Database,
    key: OptionalKey = None,
) -> TransactionView:
    """Replace the posted details against a known version."""
    return await service.update(db, owner.id, transaction_id, payload, key=key)


@router.delete("")
async def delete_all(owner: Owner, db: Database) -> dict[str, int]:
    """Delete all transactions, candidates, and linked splits for the caller (testing reset)."""
    return await service.delete_all(db, owner.id)


@router.delete("/{transaction_id}")
async def void(transaction_id: UUID, owner: Owner, db: Database) -> TransactionView:
    """Void a posting without erasing it."""
    return await service.void(db, owner.id, transaction_id)


@review_router.post("", status_code=201)
async def stage_candidate(
    payload: CandidateCreate, owner: Owner, db: Database
) -> CandidateView:
    """Stage an observation without posting it or accessing a provider."""
    return await review.stage(db, owner.id, payload)


@review_router.get("")
async def list_candidates(
    owner: Owner,
    db: Database,
    status: CandidateStatus = "PENDING",
    page: Annotated[int, Query(ge=1, le=1_000_000)] = 1,
    limit: Annotated[int, Query(ge=1, le=100)] = 25,
) -> Page[CandidateView]:
    """List candidates for one owner and review state."""
    return await queries.list_candidates(db, owner.id, status, page, limit)


@review_router.patch("/{candidate_id}")
async def edit_candidate(
    candidate_id: UUID,
    request: RevisionDraft,
    owner: Owner,
    db: Database,
) -> CandidateView:
    """Save review edits without posting."""
    return await review.edit_candidate(db, owner.id, candidate_id, request)


@review_router.get("/{candidate_id}/matches")
async def candidate_matches(candidate_id: UUID, owner: Owner, db: Database) -> list[CandidateMatch]:
    """Retrieve server-ranked review suggestions for an owned candidate."""
    return await review.matches(db, owner.id, candidate_id)


@review_router.post("/{candidate_id}/decisions")
async def decide(
    candidate_id: UUID, request: Decision, owner: Owner, db: Database
) -> CandidateView:
    """Confirm, reject, or explicitly associate the candidate with a posting."""
    return await review.decide(db, owner.id, candidate_id, request)
