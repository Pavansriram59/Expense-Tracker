"""Authenticated recurring payments and bill reminders."""

from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, Query

from app.modules.recurring import confirmation, matching, service
from app.modules.recurring.processing import schedules_for
from app.modules.recurring.schemas import (
    AttemptView, ConfirmInput, OccurrenceView, Preferences, ScheduleEdit, ScheduleInput, ScheduleView, StateInput, Workspace,
)
from app.modules.transactions.postings import lock_owner
from app.modules.transactions.queries import transaction_view
from app.modules.transactions.router import Database, Key, Owner
from app.modules.transactions.schemas import TransactionView

router = APIRouter(prefix="/recurring", tags=["recurring"])


@router.get("")
async def schedules(owner: Owner, db: Database) -> list[ScheduleView]:
    """List the caller's rules, including inactive history."""
    return await service.views(db, owner.id, await schedules_for(db, owner.id))


@router.post("", status_code=201)
async def create(body: ScheduleInput, owner: Owner, db: Database) -> ScheduleView:
    """Create a rule without moving any money."""
    return await service.save(db, owner.id, body)


@router.post("/sync")
async def sync(owner: Owner, db: Database) -> Workspace:
    """Process expected occurrences and refresh the reminder view."""
    return await service.sync(db, owner.id)


@router.get("/upcoming")
async def upcoming(owner: Owner, db: Database) -> list[OccurrenceView]:
    """Read processed upcoming and overdue expectations."""
    return await service.upcoming(db, owner.id)


@router.get("/preferences")
async def preferences(owner: Owner, db: Database) -> Preferences:
    """Read the caller's reminder settings."""
    return await service.preferences(db, owner.id)


@router.put("/preferences")
async def set_preferences(body: Preferences, owner: Owner, db: Database) -> Preferences:
    """Change reminder defaults without changing due dates."""
    return await service.set_preferences(db, owner.id, body)


@router.get("/occurrences/{occurrence_id}/matches")
async def matches(occurrence_id: UUID, owner: Owner, db: Database) -> list[TransactionView]:
    """Show compatible owned postings for explicit link review."""
    await lock_owner(db, owner.id, read=True)
    row, _, _ = await service.owned_occurrence(db, owner.id, occurrence_id)
    return [await transaction_view(db, target) for target in await matching.attachable(db, row)]


@router.post("/occurrences/{occurrence_id}/confirm")
async def confirm(occurrence_id: UUID, key: Key, body: ConfirmInput, owner: Owner, db: Database) -> OccurrenceView:
    """Record an actual payment or link a verified existing transaction."""
    return await confirmation.confirm(db, owner.id, occurrence_id, key, body)


@router.post("/occurrences/{occurrence_id}/dismiss")
async def dismiss(occurrence_id: UUID, owner: Owner, db: Database) -> OccurrenceView:
    """Dismiss an expected bill reminder."""
    return await service.dismiss(db, owner.id, occurrence_id)


@router.get("/occurrences/{occurrence_id}/attempts")
async def attempts(
    occurrence_id: UUID, owner: Owner, db: Database, offset: Annotated[int, Query(ge=0)] = 0,
) -> list[AttemptView]:
    """Read results of explicit payment confirmations."""
    return await confirmation.attempts(db, owner.id, occurrence_id, offset)


@router.get("/{schedule_id}")
async def detail(schedule_id: UUID, owner: Owner, db: Database) -> ScheduleView:
    """Show the current version and upcoming date of an owned schedule."""
    row = await service.owned_schedule(db, owner.id, schedule_id)
    return (await service.views(db, owner.id, [row]))[0]


@router.put("/{schedule_id}")
async def update(schedule_id: UUID, body: ScheduleEdit, owner: Owner, db: Database) -> ScheduleView:
    """Replace the rule for future occurrences."""
    return await service.save(db, owner.id, body, schedule_id, body.version)


@router.post("/{schedule_id}/state")
async def change_state(schedule_id: UUID, body: StateInput, owner: Owner, db: Database) -> ScheduleView:
    """Pause, resume or cancel a schedule."""
    return await service.change_state(db, owner.id, schedule_id, body)


@router.delete("/{schedule_id}")
async def cancel(schedule_id: UUID, version: Annotated[int, Query(ge=1)], owner: Owner, db: Database) -> ScheduleView:
    """Cancel the rule without losing recorded history."""
    return await service.change_state(db, owner.id, schedule_id, StateInput(version=version, status="CANCELLED"))


@router.get("/{schedule_id}/history")
async def history(
    schedule_id: UUID, owner: Owner, db: Database, offset: Annotated[int, Query(ge=0)] = 0,
) -> list[OccurrenceView]:
    """Read one page of expected and confirmed occurrence history."""
    return await service.history(db, owner.id, schedule_id, offset)
