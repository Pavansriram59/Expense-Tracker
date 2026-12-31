"""Confirm a real payment using the existing locked ledger service."""

from datetime import UTC, date, datetime, timedelta
from decimal import Decimal
from hashlib import sha256
from uuid import UUID

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import AppException, ConflictException, ValidationException
from app.modules.accounts.models import Account
from app.modules.finance_periods import ist_midnight
from app.modules.ingestion.contracts import NormalizedTransaction
from app.modules.ingestion.repository import PendingCandidate
from app.modules.recurring.calendar import today_ist
from app.modules.recurring.matching import actual_day, attachable, link, merchant, same_payment
from app.modules.recurring.models import ConfirmationAttempt, Occurrence
from app.modules.recurring.schemas import AttemptView, ConfirmInput, OccurrenceView
from app.modules.recurring.service import owned_occurrence, preferences, view_occurrence
from app.modules.transactions.models import Transaction
from app.modules.transactions.postings import lock_owner
from app.modules.transactions.queries import owned_transaction
from app.modules.transactions.schemas import Draft
from app.modules.transactions.service import TransactionService, fingerprint


async def confirm(
    db: AsyncSession, owner: UUID, occurrence_id: UUID, key: str, body: ConfirmInput,
) -> OccurrenceView:
    """Serialize concurrent payment attempts and keep recoverable business failures."""
    await lock_owner(db, owner)
    row, schedule, posting = await owned_occurrence(db, owner, occurrence_id)
    prefs, today = await preferences(db, owner), today_ist()
    digest = fingerprint(body)
    prior = await db.scalar(select(ConfirmationAttempt).where(
        ConfirmationAttempt.occurrence_id == row.id, ConfirmationAttempt.request_key == key,
    ).order_by(ConfirmationAttempt.sequence.desc()).limit(1))
    if prior is not None and prior.request_hash != digest:
        raise ConflictException("Occurrence key already used for a different request.", code="IDEMPOTENCY_CONFLICT")
    if prior is not None and prior.error_code is None:
        return view_occurrence(row, schedule, posting, prefs, today)
    if posting is not None:
        raise ConflictException("This occurrence already has a confirmed payment.")
    if schedule.status == "CANCELLED":
        raise ConflictException("This schedule was cancelled.")
    row.attempts += 1
    await db.flush()
    try:
        async with db.begin_nested():
            posting = await _resolve(db, row, body, today, key)
            link(row, posting)
            await db.flush()
    except AppException as error:
        if error.status_code >= 500:
            raise
        posting = None
        row.last_error, row.last_error_detail = error.code, error.detail
    db.add(ConfirmationAttempt(
        occurrence_id=row.id, sequence=row.attempts, recorded_at=datetime.now(UTC),
        request_key=key, request_hash=digest, transaction_id=posting.id if posting else None,
        error_code=row.last_error,
    ))
    await db.flush()
    return view_occurrence(row, schedule, posting, prefs, today)


async def attempts(db: AsyncSession, owner: UUID, occurrence_id: UUID, offset: int) -> list[AttemptView]:
    """List the owner's immutable confirmation audit records newest first."""
    await owned_occurrence(db, owner, occurrence_id)
    query = select(ConfirmationAttempt).where(ConfirmationAttempt.occurrence_id == occurrence_id).order_by(
        ConfirmationAttempt.sequence.desc(),
    ).offset(offset).limit(100)
    return [AttemptView(
        sequence=row.sequence, recorded_at=row.recorded_at.replace(tzinfo=row.recorded_at.tzinfo or UTC).astimezone(UTC),
        outcome="FAILED" if row.error_code else "CONFIRMED", error_code=row.error_code, transaction_id=row.transaction_id,
    ) for row in await db.scalars(query)]


async def _resolve(db: AsyncSession, row: Occurrence, body: ConfirmInput, today: date, key: str) -> Transaction:
    if body.transaction_id is not None:
        target = await owned_transaction(db, row.user_id, body.transaction_id)
        linked = await db.scalar(select(Occurrence.id).where(Occurrence.transaction_id == target.id))
        if target.voided_at is not None or not same_payment(row, target) or linked is not None:
            raise ConflictException("Select an unassigned compatible payment.")
        return target
    payment_date = body.payment_date
    if payment_date is None or not date(1900, 1, 1) <= payment_date <= today:
        raise ValidationException("Enter a valid payment date that is not in the future.")
    if await possible_existing(db, row, payment_date):
        raise ConflictException("Link the existing transaction or confirm the possible import in Pending review.",
                                code="POTENTIAL_DUPLICATE")
    snapshot = row.snapshot
    draft = Draft(
        account_id=snapshot["account_id"], transaction_type=snapshot["transaction_type"], amount=snapshot["amount"],
        currency=snapshot["currency"], category=snapshot["category"], description=snapshot["name"],
        transaction_date=ist_midnight(payment_date),
    )
    ledger_key = f"recurring:{row.id}:{sha256(key.encode()).hexdigest()}"
    posted = await TransactionService().create(db, row.user_id, draft, ledger_key, allow_separate=True)
    target = await owned_transaction(db, row.user_id, posted.id)
    if target.voided_at is not None:
        raise ConflictException("Use a new confirmation key after a payment is voided.")
    return target


async def possible_existing(db: AsyncSession, row: Occurrence, day: date) -> bool:
    """Someone may already have paid: prefer linking/review over another posting."""
    snapshot = row.snapshot
    label = merchant(snapshot["name"])
    if any(actual_day(item) == day or (
        merchant(item.description) == label and abs((actual_day(item) - day).days) <= 1
    ) for item in await attachable(db, row, day)):
        return True
    account = await db.get(Account, UUID(snapshot["account_id"]))
    candidates = await db.scalars(select(PendingCandidate).where(
        PendingCandidate.owner_id == row.user_id, PendingCandidate.status == "PENDING",
        PendingCandidate.facts["currency"].as_string() == snapshot["currency"],
    ))
    expected_direction = "debit" if snapshot["transaction_type"] == "EXPENSE" else "credit"
    for item in candidates:
        facts = NormalizedTransaction.model_validate(item.facts)
        if (facts.kind == "payment" and facts.timestamp
                and day - timedelta(days=1) <= facts.timestamp.date() <= day + timedelta(days=1)
                and facts.direction == expected_direction and facts.amount == Decimal(snapshot["amount"])
                and (merchant(facts.merchant) == label or (
                    account and account.account_number_suffix and facts.account_reference == account.account_number_suffix
                ))):
            return True
    return False
