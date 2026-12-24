"""Locked, atomic updates to account balance positions."""

from collections import defaultdict
from decimal import Decimal
from uuid import UUID

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import (
    ConflictException,
    NotFoundException,
    ValidationException,
)
from app.modules.accounts.models import Account
from app.modules.transactions.models import Transaction
from app.modules.transactions.schemas import Draft
from app.modules.users.models import User

BALANCE_LIMIT = Decimal("999999999999.99")


async def lock_owner(db: AsyncSession, owner: UUID, *, read: bool = False) -> None:
    """Serialize ledger writes and protect multi-query financial reads."""
    await db.execute(select(User.id).where(User.id == owner).with_for_update(read=read))


def effects(posting: Draft | Transaction) -> dict[UUID, Decimal]:
    """Translate one positive amount into signed account legs."""
    amount = Decimal(posting.amount)
    if posting.transaction_type == "TRANSFER" and posting.to_account_id is not None:
        return {posting.account_id: -amount, posting.to_account_id: amount}
    return {
        posting.account_id: amount if posting.transaction_type == "INCOME" else -amount
    }


def validate_legs(accounts: dict[UUID, Account], draft: Draft) -> None:
    """Enforce current account rules for new effects, not reversals."""
    for account_id in effects(draft):
        account = accounts[account_id]
        if account.archived_at is not None:
            raise ConflictException(
                "Posting account is archived.", code="ACCOUNT_ARCHIVED"
            )
        if account.currency != draft.currency:
            raise ValidationException(
                "Account and posting currencies must match.", code="CURRENCY_MISMATCH"
            )
    if (
        draft.transaction_type == "TRANSFER"
        and accounts[draft.account_id].account_type == "CREDIT_CARD"
    ):
        raise ValidationException(
            "A transfer cannot originate from a credit card.", code="INVALID_TRANSFER"
        )


async def apply_effects(
    db: AsyncSession,
    owner: UUID,
    *,
    previous: Transaction | None = None,
    replacement: Draft | None = None,
) -> None:
    """Apply net deltas under ordered row locks, or reject without changing any position."""
    changes: defaultdict[UUID, Decimal] = defaultdict(Decimal)
    if previous is not None:
        for account_id, amount in effects(previous).items():
            changes[account_id] -= amount
    if replacement is not None:
        for account_id, amount in effects(replacement).items():
            changes[account_id] += amount
    query = (
        select(Account)
        .where(Account.user_id == owner, Account.id.in_(changes))
        .order_by(Account.id)
        .with_for_update()
        .execution_options(populate_existing=True)
    )
    accounts = {account.id: account for account in await db.scalars(query)}
    if accounts.keys() != changes.keys():
        raise NotFoundException("Account not found.", code="ACCOUNT_NOT_FOUND")
    if replacement is not None:
        validate_legs(accounts, replacement)
    positions = {}
    for account_id, delta in changes.items():
        account = accounts[account_id]
        result = account.current_balance + delta
        if abs(result) > BALANCE_LIMIT:
            raise ConflictException(
                "Account balance would exceed storage limits.", code="BALANCE_LIMIT"
            )
        if (
            replacement is not None
            and account.account_type != "CREDIT_CARD"
            and delta < 0
            and result < 0
        ):
            raise ConflictException("Insufficient funds.", code="INSUFFICIENT_FUNDS")
        positions[account_id] = result
    for account_id, result in positions.items():
        accounts[account_id].current_balance = result
