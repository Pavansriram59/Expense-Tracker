"""Owner-scoped split creation and allocation corrections."""

from decimal import Decimal
from uuid import UUID

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import ConflictException, NotFoundException, ValidationException
from app.modules.split_expenses.allocation import allocate, decimal_amount
from app.modules.split_expenses.models import Friend, SplitBill, SplitMember, SplitRevision
from app.modules.split_expenses.queries import bill_members, owned_split, split_view
from app.modules.split_expenses.schemas import SplitCreate, SplitEdit, SplitView
from app.modules.transactions.models import Transaction
from app.modules.transactions.postings import lock_owner
from app.modules.transactions.queries import owned_transaction
from app.modules.transactions.service import require_version


def require_active(posting: Transaction) -> None:
    """Reject non-expenses and prevent mutations of historical voided splits."""
    if posting.transaction_type != "EXPENSE":
        raise ValidationException("Only posted expenses can be split.", code="NOT_EXPENSE")
    if posting.voided_at is not None:
        raise ConflictException("This payment was voided.", code="PAYMENT_VOIDED")


async def snapshot(db: AsyncSession, view: SplitView) -> None:
    """Keep the allocation revision even after subsequent corrections."""
    db.add(SplitRevision(split_id=view.id, version=view.version, snapshot=view.model_dump(mode="json")))
    await db.flush()


async def apply_allocation(
    db: AsyncSession, bill: SplitBill, shares: dict[UUID | None, int], existing: dict[UUID, SplitMember],
) -> list[SplitMember]:
    """Replace shares while preserving net cash collections per friend."""
    bill.personal_amount = decimal_amount(shares[None])
    for friend, member in existing.items():
        if decimal_amount(shares.get(friend, 0)) < member.settled_amount:
            raise ConflictException("A share cannot be lower than its net receipts.", code="SHARE_ALREADY_PAID")
        if friend not in shares:
            await db.delete(member)
    result = []
    for friend, units in shares.items():
        if friend is None:
            continue
        member = existing.get(friend)
        if member is None:
            member = SplitMember(split_id=bill.id, friend_id=friend, settled_amount=Decimal(0))
            db.add(member)
        member.amount = decimal_amount(units)
        result.append(member)
    return sorted(result, key=lambda member: member.friend_id)


async def validate_friends(db: AsyncSession, owner: UUID, new_ids: set[UUID]) -> None:
    """Authorize friend references and disallow new debts for archived contacts."""
    contacts = list(await db.scalars(select(Friend).where(Friend.user_id == owner, Friend.id.in_(new_ids))))
    if len(contacts) != len(new_ids):
        raise NotFoundException("Friend not found.", code="FRIEND_NOT_FOUND")
    if any(row.archived for row in contacts):
        raise ConflictException("Restore archived friends before adding them.", code="FRIEND_ARCHIVED")


class SplitExpenseService:
    """Maintain split allocations independently of the original cash payment."""

    async def create(self, db: AsyncSession, owner: UUID, request: SplitCreate) -> SplitView:
        """Allocate one eligible, versioned canonical expense."""
        await lock_owner(db, owner)
        posting = await owned_transaction(db, owner, request.transaction_id)
        require_active(posting)
        require_version(request.version, posting.version)
        exists = await db.scalar(select(SplitBill.id).where(SplitBill.transaction_id == posting.id))
        if exists is not None:
            raise ConflictException("This payment already has a split.", code="ALREADY_SPLIT")
        bill = SplitBill(
            user_id=owner,
            transaction_id=posting.id,
            group_id=request.group_id,
            gross_amount=posting.amount,
            refunded_amount=Decimal(0),
            personal_amount=posting.amount,
            strategy=request.allocation.strategy,
        )
        db.add(bill)
        await db.flush()
        return await self._allocate(db, bill, posting, request, {}, existing_group_id=None)

    async def edit(self, db: AsyncSession, owner: UUID, split_id: UUID, request: SplitEdit) -> SplitView:
        """Correct an allocation against the latest refundable amount."""
        await lock_owner(db, owner)
        bill, posting = await owned_split(db, owner, split_id)
        require_active(posting)
        require_version(request.version, bill.version)
        previous_group_id = bill.group_id
        if "group_id" in request.model_fields_set:
            bill.group_id = request.group_id
        bill.version += 1
        return await self._allocate(
            db, bill, posting, request, await bill_members(db, bill.id), existing_group_id=previous_group_id,
        )

    async def _allocate(
        self,
        db: AsyncSession,
        bill: SplitBill,
        posting: Transaction,
        request: SplitEdit,
        members: dict[UUID, SplitMember],
        *,
        existing_group_id: UUID | None = None,
    ) -> SplitView:
        shares = allocate(bill.gross_amount - bill.refunded_amount, request.allocation)
        friend_ids = {friend for friend in shares if friend is not None}
        new_ids = friend_ids - set(members)
        await validate_friends(db, bill.user_id, new_ids)
        if bill.group_id is not None:
            from app.modules.split_expenses.groups import validate_group_for_split

            await validate_group_for_split(
                db, bill.user_id, bill.group_id, friend_ids, existing_group_id=existing_group_id,
            )
        bill.strategy = request.allocation.strategy
        changed = await apply_allocation(db, bill, shares, members)
        view = split_view(bill, posting, changed)
        await snapshot(db, view)
        return view
