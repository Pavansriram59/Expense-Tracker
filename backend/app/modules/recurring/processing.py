"""Materialize calendar occurrences without creating financial transactions."""

from collections.abc import Iterable
from datetime import date, timedelta
from uuid import UUID, uuid5

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.modules.recurring.calendar import next_date
from app.modules.recurring.models import Occurrence, Schedule
from app.modules.recurring.schemas import ScheduleInput


def planned_date(terms: ScheduleInput, floor: date) -> date | None:
    """Return an anchored occurrence inside the inclusive rule range."""
    due = next_date(terms.start_date, terms.frequency, floor)
    return due if due.year <= 9998 and (terms.end_date is None or due <= terms.end_date) else None


async def schedules_for(db: AsyncSession, owner: UUID) -> list[Schedule]:
    """Return only schedules owned by the authenticated user."""
    return list(await db.scalars(select(Schedule).where(Schedule.user_id == owner)
                                 .order_by(Schedule.created_at, Schedule.id)))


async def ensure_date(
    db: AsyncSession, owner: UUID, schedules: Iterable[Schedule], day: date,
) -> None:
    """Create the expected row on demand when observing a payment on its due date."""
    existing = set(await db.scalars(select(Occurrence.schedule_id).where(
        Occurrence.user_id == owner, Occurrence.due_date == day,
    )))
    for schedule in schedules:
        if schedule.account_id is None or schedule.status != "ACTIVE" or day < schedule.effective_from:
            continue
        terms = ScheduleInput.model_validate(schedule.terms)
        if schedule.id not in existing and planned_date(terms, day) == day:
            db.add(_occurrence(schedule, day))
    await db.flush()


def _occurrence(schedule: Schedule, due: date) -> Occurrence:
    return Occurrence(
        id=uuid5(schedule.id, due.isoformat()), schedule_id=schedule.id, user_id=schedule.user_id,
        due_date=due, snapshot={**schedule.terms, "currency": schedule.currency}, dismissed=False, attempts=0,
    )


async def materialize(db: AsyncSession, schedule: Schedule, horizon: date) -> None:
    """Advance the bounded cursor atomically; existing rows are idempotent replays."""
    if schedule.status != "ACTIVE" or schedule.cursor is None or schedule.cursor > horizon:
        return
    terms = ScheduleInput.model_validate(schedule.terms)
    existing = set(await db.scalars(select(Occurrence.due_date).where(
        Occurrence.schedule_id == schedule.id, Occurrence.due_date.between(schedule.cursor, horizon),
    )))
    due = schedule.cursor
    for _ in range(120):
        if due is None or due > horizon:
            break
        if due not in existing:
            db.add(_occurrence(schedule, due))
        due = planned_date(terms, due + timedelta(days=1))
    schedule.cursor = due
    await db.flush()
