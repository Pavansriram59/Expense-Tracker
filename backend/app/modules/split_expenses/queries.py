"""Read projections and safeguards shared with the canonical ledger."""

from collections import defaultdict
from decimal import Decimal
from uuid import UUID

from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import ConflictException, NotFoundException
from app.modules.split_expenses.models import SplitBill, SplitMember
from app.modules.split_expenses.schemas import ShareView, SplitView, money
from app.modules.transactions.models import Transaction


async def owned_split(db: AsyncSession, owner: UUID, split_id: UUID) -> tuple[SplitBill, Transaction]:
    """Return the caller's bill and its canonical posting."""
    pair = (await db.execute(
        select(SplitBill, Transaction).join(Transaction, SplitBill.transaction_id == Transaction.id)
        .where(SplitBill.id == split_id, SplitBill.user_id == owner, Transaction.user_id == owner)
    )).one_or_none()
    if pair is None:
        raise NotFoundException("Split not found.", code="SPLIT_NOT_FOUND")
    return pair[0], pair[1]


async def bill_members(db: AsyncSession, split_id: UUID) -> dict[UUID, SplitMember]:
    """Return shares in stable UUID order for refund apportionment."""
    query = select(SplitMember).where(SplitMember.split_id == split_id).order_by(SplitMember.friend_id)
    return {row.friend_id: row for row in await db.scalars(query)}


def split_view(bill: SplitBill, posting: Transaction, members: list[SplitMember]) -> SplitView:
    """Render money and suppress outstanding obligations on voided payments."""
    voided = posting.voided_at is not None
    return SplitView(
        id=bill.id, transaction_id=posting.id, group_id=bill.group_id, description=posting.description,
        currency=posting.currency, gross_amount=money(bill.gross_amount), personal_amount=money(bill.personal_amount),
        refunded_amount=money(bill.refunded_amount), strategy=bill.strategy, version=bill.version,
        voided=voided, shares=[
            ShareView(
                friend_id=row.friend_id, amount=money(row.amount), settled_amount=money(row.settled_amount),
                outstanding_amount=money(Decimal(0) if voided else row.amount - row.settled_amount),
            )
            for row in members
        ],
    )


async def list_splits(db: AsyncSession, owner: UUID) -> list[SplitView]:
    """Load split and member views in one database statement."""
    rows = await db.execute(
        select(SplitBill, Transaction, SplitMember)
        .join(Transaction, SplitBill.transaction_id == Transaction.id)
        .outerjoin(SplitMember, SplitBill.id == SplitMember.split_id)
        .where(SplitBill.user_id == owner, Transaction.user_id == owner)
        .order_by(SplitBill.created_at.desc(), SplitBill.id, SplitMember.friend_id)
    )
    bills: dict[UUID, tuple[SplitBill, Transaction]] = {}
    members: dict[UUID, list[SplitMember]] = defaultdict(list)
    for bill, posting, member in rows:
        bills[bill.id] = bill, posting
        if member is not None:
            members[bill.id].append(member)
    return [split_view(bill, posting, members[bill.id]) for bill, posting in bills.values()]


async def receivables(db: AsyncSession, owner: UUID) -> dict[UUID, dict[str, Decimal]]:
    """Sum remaining friend debt by contact and currency."""
    rows = await db.execute(
        select(SplitMember.friend_id, Transaction.currency, func.sum(SplitMember.amount - SplitMember.settled_amount))
        .join(SplitBill, SplitBill.id == SplitMember.split_id)
        .join(Transaction, Transaction.id == SplitBill.transaction_id)
        .where(SplitBill.user_id == owner, Transaction.user_id == owner, Transaction.voided_at.is_(None))
        .group_by(SplitMember.friend_id, Transaction.currency)
    )
    result: dict[UUID, dict[str, Decimal]] = defaultdict(dict)
    for friend, currency, amount in rows:
        result[friend][currency] = amount
    return result


async def guard_ledger_change(
    db: AsyncSession, posting: Transaction, *, void: bool = False, financial_change: bool = False
) -> None:
    """Protect split invariants when older clients edit or void a transaction."""
    bill = await db.scalar(select(SplitBill).where(
        SplitBill.transaction_id == posting.id, SplitBill.user_id == posting.user_id,
    ))
    if bill is None:
        return
    if financial_change:
        raise ConflictException(
            "Cannot change the amount, account or date of a split payment.", code="SPLIT_PAYMENT_LOCKED",
        )
    if void:
        collected = await db.scalar(select(SplitMember.friend_id).where(
            SplitMember.split_id == bill.id, SplitMember.settled_amount > 0,
        ).limit(1))
        if collected is not None or bill.refunded_amount > 0:
            raise ConflictException(
                "A payment with net receipts or merchant refunds cannot be voided.", code="SPLIT_PAYMENT_LOCKED",
            )
