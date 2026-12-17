"""Owner-scoped schedule mutations and reminder projections."""

from datetime import date, timedelta
from decimal import Decimal
from uuid import UUID

from sqlalchemy import Select, and_, case, func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import ConflictException, NotFoundException, ValidationException
from app.modules.accounts.models import Account
from app.modules.recurring.calendar import today_utc
from app.modules.recurring.models import Occurrence, ReminderPreference, Schedule
from app.modules.recurring.processing import materialize, planned_date, schedules_for
from app.modules.recurring.schemas import OccurrenceView, Preferences, ScheduleInput, ScheduleView, StateInput, Workspace
from app.modules.transactions.models import Transaction
from app.modules.transactions.postings import lock_owner
from app.modules.transactions.service import require_version


async def owned_schedule(db: AsyncSession, owner: UUID, schedule_id: UUID) -> Schedule:
    """Load a schedule without revealing foreign records."""
    row = await db.scalar(select(Schedule).where(Schedule.id == schedule_id, Schedule.user_id == owner))
    if row is None:
        raise NotFoundException("Recurring schedule not found.")
    return row


def occurrence_query() -> Select[tuple[Occurrence, Schedule, Transaction]]:
    """Join actual ledger state without treating a voided posting as a payment."""
    return select(Occurrence, Schedule, Transaction).join(
        Schedule, Schedule.id == Occurrence.schedule_id,
    ).outerjoin(Transaction, and_(Transaction.id == Occurrence.transaction_id, Transaction.voided_at.is_(None)))


async def owned_occurrence(
    db: AsyncSession, owner: UUID, occurrence_id: UUID,
) -> tuple[Occurrence, Schedule, Transaction | None]:
    """Load one owned occurrence with its current ledger state."""
    row = (await db.execute(occurrence_query().where(
        Occurrence.id == occurrence_id, Occurrence.user_id == owner,
    ))).one_or_none()
    if row is None:
        raise NotFoundException("Recurring occurrence not found.")
    return tuple(row)


async def preferences(db: AsyncSession, owner: UUID) -> Preferences:
    """Read reminder defaults when no personalized settings exist."""
    row = await db.get(ReminderPreference, owner)
    return Preferences(enabled=row.enabled, lead_days=row.lead_days) if row else Preferences()


async def set_preferences(db: AsyncSession, owner: UUID, body: Preferences) -> Preferences:
    """Update reminder delivery for the current owner."""
    await lock_owner(db, owner)
    row = await db.get(ReminderPreference, owner)
    if row is None:
        row = ReminderPreference(user_id=owner)
        db.add(row)
    row.enabled, row.lead_days = body.enabled, body.lead_days
    await db.flush()
    return body


def view_occurrence(
    row: Occurrence, schedule: Schedule, posting: Transaction | None, prefs: Preferences, today: date,
) -> OccurrenceView:
    """Derive payment state, lead time and visibility from the live ledger."""
    status = "UPCOMING" if row.due_date > today else "DUE" if row.due_date == today else "OVERDUE"
    if posting is not None:
        status = "PAID"
    elif schedule.status == "CANCELLED":
        status = "CANCELLED"
    snapshot = row.snapshot
    lead = snapshot["reminder_days"] if snapshot["reminder_days"] is not None else prefs.lead_days
    is_bill = snapshot["transaction_type"] == "EXPENSE"
    reminder_at = row.due_date - timedelta(days=lead) if is_bill else None
    return OccurrenceView(
        id=row.id, schedule_id=schedule.id, name=snapshot["name"], currency=snapshot["currency"],
        transaction_type=snapshot["transaction_type"], amount=snapshot["amount"], due_date=row.due_date,
        status=status, transaction_id=posting.id if posting else None, reminder_at=reminder_at,
        reminder_visible=bool(prefs.enabled and reminder_at and reminder_at <= today
                              and not row.dismissed and posting is None and schedule.status == "ACTIVE"),
        dismissed=row.dismissed, attempts=row.attempts, last_error=row.last_error, last_error_detail=row.last_error_detail,
    )


def _schedule_view(row: Schedule, next_due: date | None) -> ScheduleView:
    return ScheduleView(**row.terms, id=row.id, currency=row.currency, status=row.status,
                        version=row.version, next_due_date=next_due if row.status == "ACTIVE" else None)


async def views(db: AsyncSession, owner: UUID, rows: list[Schedule]) -> list[ScheduleView]:
    """Get the next calendar date without dropping the already processed preview."""
    today = today_utc()
    upcoming = dict((await db.execute(select(Occurrence.schedule_id, func.min(Occurrence.due_date)).outerjoin(
        Transaction, and_(Transaction.id == Occurrence.transaction_id, Transaction.voided_at.is_(None)),
    ).where(
        Occurrence.user_id == owner, Occurrence.due_date >= today, Transaction.id.is_(None),
    ).group_by(Occurrence.schedule_id))).all())
    return [_schedule_view(row, upcoming.get(row.id) or (
        planned_date(ScheduleInput.model_validate(row.terms), max(today, row.cursor)) if row.cursor else None
    )) for row in rows]


async def save(
    db: AsyncSession, owner: UUID, body: ScheduleInput, schedule_id: UUID | None = None, version: int = 1,
) -> ScheduleView:
    """Validate the account and replace only not-yet-due, unpaid expectations."""
    await lock_owner(db, owner)
    account = await db.scalar(select(Account).where(Account.id == body.account_id, Account.user_id == owner))
    if account is None:
        raise NotFoundException("Account not found.", code="ACCOUNT_NOT_FOUND")
    if account.archived_at is not None:
        raise ValidationException("Select an active account.")
    today = today_utc()
    row = await owned_schedule(db, owner, schedule_id) if schedule_id else Schedule(user_id=owner, status="ACTIVE", version=0)
    effective = body.start_date
    if schedule_id:
        require_version(version, row.version)
        if row.status == "CANCELLED":
            raise ConflictException("Cancelled schedules cannot be edited.")
        await materialize(db, row, today)
        if row.cursor and row.cursor <= today and row.status == "ACTIVE":
            raise ConflictException("Process the earlier occurrences before editing.")
        effective = max(body.start_date, today + timedelta(days=1))
    row.account_id, row.currency = account.id, account.currency
    row.terms = body.model_dump(mode="json", exclude={"version"}) | {"amount": f"{Decimal(body.amount):.2f}"}
    if schedule_id:
        await _replace_preview(db, row, body, effective, today)
    row.effective_from, row.cursor = effective, planned_date(body, effective)
    row.version += 1
    db.add(row)
    await db.flush()
    return (await views(db, owner, [row]))[0]


async def _replace_preview(
    db: AsyncSession, row: Schedule, body: ScheduleInput, effective: date, today: date,
) -> None:
    previews = await db.scalars(select(Occurrence).where(
        Occurrence.schedule_id == row.id, Occurrence.due_date > today,
        Occurrence.transaction_id.is_(None), Occurrence.attempts == 0,
    ))
    for occurrence in previews:
        due = occurrence.due_date
        if due >= effective and planned_date(body, due) == due:
            occurrence.snapshot = {**row.terms, "currency": row.currency}
        else:
            await db.delete(occurrence)


async def change_state(db: AsyncSession, owner: UUID, schedule_id: UUID, body: StateInput) -> ScheduleView:
    """Pause, resume or permanently cancel without deleting history."""
    await lock_owner(db, owner)
    row = await owned_schedule(db, owner, schedule_id)
    if row.status != body.status:
        require_version(body.version, row.version)
        if row.status == "CANCELLED":
            raise ConflictException("Cancelled schedules cannot be resumed.")
        row.status = body.status
        row.version += 1
        await db.flush()
    return (await views(db, owner, [row]))[0]


async def upcoming(db: AsyncSession, owner: UUID) -> list[OccurrenceView]:
    """Return active unconfirmed expectations and reminders in due order."""
    today = today_utc()
    prefs = await preferences(db, owner)
    query = occurrence_query().where(
        Occurrence.user_id == owner, Schedule.status == "ACTIVE", Transaction.id.is_(None),
        Occurrence.due_date <= today + timedelta(days=30),
    ).order_by(
        case((Occurrence.due_date >= today, 0), else_=1),
        case((Occurrence.due_date >= today, Occurrence.due_date), else_=None),
        Occurrence.due_date.desc(), Occurrence.id,
    ).limit(250)
    return [view_occurrence(row, schedule, posting, prefs, today) for row, schedule, posting in await db.execute(query)]


async def sync(db: AsyncSession, owner: UUID) -> Workspace:
    """Advance all due schedules under the same lock as ledger confirmation."""
    await lock_owner(db, owner)
    today = today_utc()
    rows = await schedules_for(db, owner)
    horizon = today + timedelta(days=30)
    for row in rows:
        await materialize(db, row, horizon)
    return Workspace(
        schedules=await views(db, owner, rows), upcoming=await upcoming(db, owner), preferences=await preferences(db, owner),
        more_due=any(row.status == "ACTIVE" and row.cursor and row.cursor <= horizon for row in rows),
    )


async def history(db: AsyncSession, owner: UUID, schedule_id: UUID, offset: int) -> list[OccurrenceView]:
    """Page through the original expected dates and their current outcomes."""
    await lock_owner(db, owner, read=True)
    await owned_schedule(db, owner, schedule_id)
    prefs, today = await preferences(db, owner), today_utc()
    query = occurrence_query().where(
        Occurrence.user_id == owner, Occurrence.schedule_id == schedule_id,
    ).order_by(Occurrence.due_date.desc()).offset(offset).limit(100)
    return [view_occurrence(row, schedule, posting, prefs, today) for row, schedule, posting in await db.execute(query)]


async def dismiss(db: AsyncSession, owner: UUID, occurrence_id: UUID) -> OccurrenceView:
    """Mark the one stored reminder dismissed; retries do not create other reminders."""
    await lock_owner(db, owner)
    row, schedule, posting = await owned_occurrence(db, owner, occurrence_id)
    row.dismissed = True
    await db.flush()
    return view_occurrence(row, schedule, posting, await preferences(db, owner), today_utc())
