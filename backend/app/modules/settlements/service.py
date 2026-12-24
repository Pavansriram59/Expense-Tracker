"""Validated, idempotent cash events and receivable reconciliation."""

from decimal import Decimal
from hashlib import sha256
from uuid import UUID

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import ConflictException, NotFoundException, ValidationException
from app.modules.accounts.service import AccountService
from app.modules.settlements.models import Settlement
from app.modules.settlements.schemas import Receipt, Refund
from app.modules.split_expenses.allocation import apportion, cents
from app.modules.split_expenses.models import SplitMember
from app.modules.split_expenses.queries import bill_members, owned_split, split_view
from app.modules.split_expenses.service import apply_allocation, require_active, snapshot
from app.modules.transactions.postings import BALANCE_LIMIT, lock_owner
from app.modules.transactions.service import fingerprint, require_version


async def _cash_delta(
    db: AsyncSession, event: Settlement, *, allow_archived: bool = False,
) -> None:
    account = await AccountService().get(db, event.user_id, event.account_id, lock=True)
    if account.archived_at is not None and not allow_archived:
        raise ConflictException("The settlement account is archived.", code="ACCOUNT_ARCHIVED")
    if account.currency != event.currency:
        raise ValidationException("Account and expense currencies must match.", code="CURRENCY_MISMATCH")
    delta = -event.amount if event.kind == "REVERSAL" else event.amount
    balance = account.current_balance + delta
    if abs(balance) > BALANCE_LIMIT:
        raise ConflictException("Account balance would exceed storage limits.", code="BALANCE_LIMIT")
    account.current_balance = balance
    db.add(event)
    await db.flush()


async def _replay(db: AsyncSession, owner: UUID, key: str, digest: str) -> Settlement | None:
    prior = await db.scalar(select(Settlement).where(Settlement.user_id == owner, Settlement.request_key == key))
    if prior is not None and prior.request_hash != digest:
        raise ConflictException("Cash request key already used.", code="IDEMPOTENCY_CONFLICT")
    return prior


async def _member(db: AsyncSession, split_id: UUID, friend_id: UUID) -> SplitMember:
    row = await db.get(SplitMember, (split_id, friend_id))
    if row is None:
        raise NotFoundException("Friend share not found.", code="SHARE_NOT_FOUND")
    return row


class SettlementService:
    """Record split-related movements without creating income transactions."""

    async def list_owned(self, db: AsyncSession, owner: UUID) -> list[Settlement]:
        """Read immutable receipts, refunds and reversals in chronological order."""
        query = select(Settlement).where(Settlement.user_id == owner).order_by(Settlement.created_at, Settlement.id)
        return list(await db.scalars(query))

    async def receive(self, db: AsyncSession, owner: UUID, key: str, request: Receipt) -> Settlement:
        """Collect a positive amount up to the friend's current outstanding share."""
        await lock_owner(db, owner)
        digest = fingerprint(request)
        prior = await _replay(db, owner, key, digest)
        if prior is not None:
            return prior
        bill, posting = await owned_split(db, owner, request.split_id)
        require_active(posting)
        member = await _member(db, bill.id, request.friend_id)
        amount = Decimal(request.amount)
        if amount > member.amount - member.settled_amount:
            raise ConflictException("Amount exceeds the outstanding share.", code="OVER_SETTLEMENT")
        member.settled_amount += amount
        event = Settlement(
            user_id=owner, split_id=bill.id, friend_id=member.friend_id, account_id=request.account_id,
            currency=posting.currency, amount=amount, kind="RECEIPT", request_key=key, request_hash=digest,
        )
        await _cash_delta(db, event)
        return event

    async def reverse(self, db: AsyncSession, owner: UUID, event_id: UUID) -> Settlement:
        """Append a receipt compensation once and reopen the corresponding debt."""
        await lock_owner(db, owner)
        original = await db.scalar(select(Settlement).where(Settlement.id == event_id, Settlement.user_id == owner))
        if original is None:
            raise NotFoundException("Settlement not found.", code="SETTLEMENT_NOT_FOUND")
        if original.kind != "RECEIPT" or original.friend_id is None:
            raise ValidationException("Only friend receipts can be reversed.", code="NOT_RECEIPT")
        prior = await db.scalar(select(Settlement).where(Settlement.reverses_id == event_id, Settlement.user_id == owner))
        if prior is not None:
            return prior
        member = await _member(db, original.split_id, original.friend_id)
        member.settled_amount -= original.amount
        event = Settlement(
            user_id=owner, split_id=original.split_id, friend_id=original.friend_id, account_id=original.account_id,
            currency=original.currency, amount=original.amount, kind="REVERSAL", reverses_id=original.id,
        )
        await _cash_delta(db, event, allow_archived=True)
        return event

    async def refund(
        self, db: AsyncSession, owner: UUID, split_id: UUID, key: str, request: Refund,
    ) -> Settlement:
        """Credit a merchant refund and reduce personal and friend obligations atomically."""
        await lock_owner(db, owner)
        digest = sha256(f"refund:{split_id}:{fingerprint(request)}".encode()).hexdigest()
        prior = await _replay(db, owner, key, digest)
        if prior is not None:
            return prior
        bill, posting = await owned_split(db, owner, split_id)
        require_active(posting)
        require_version(request.version, bill.version)
        amount = Decimal(request.amount)
        if amount > bill.gross_amount - bill.refunded_amount:
            raise ConflictException("Refund exceeds the remaining payment.", code="OVER_REFUND")
        members = await bill_members(db, bill.id)
        units = [cents(bill.personal_amount), *(cents(member.amount) for member in members.values())]
        reductions = apportion(cents(amount), units)
        shares = dict(zip((None, *members), (unit - reduction for unit, reduction in zip(units, reductions, strict=True)), strict=True))
        bill.refunded_amount += amount
        bill.version += 1
        updated = await apply_allocation(db, bill, shares, members)
        event = Settlement(
            user_id=owner, split_id=bill.id, account_id=posting.account_id, currency=posting.currency,
            amount=amount, kind="REFUND", request_key=key, request_hash=digest,
        )
        await _cash_delta(db, event, allow_archived=True)
        await snapshot(db, split_view(bill, posting, updated))
        return event
