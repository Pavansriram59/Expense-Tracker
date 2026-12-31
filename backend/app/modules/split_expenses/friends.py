"""Friend contact mutations and currency-specific balance views."""

from uuid import UUID

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import ConflictException, NotFoundException
from app.modules.settlements.models import Settlement
from app.modules.split_expenses.models import Friend, SplitGroupMember, SplitMember
from app.modules.split_expenses.queries import receivables
from app.modules.split_expenses.schemas import FriendCreate, FriendEdit, FriendView, money
from app.modules.transactions.postings import lock_owner


class FriendService:
    """Manage private contacts independently of any other app user."""

    async def list_owned(self, db: AsyncSession, owner: UUID) -> list[FriendView]:
        """Return contacts, including archived ones, and outstanding balances."""
        await lock_owner(db, owner, read=True)
        contacts = list(await db.scalars(
            select(Friend).where(Friend.user_id == owner).order_by(Friend.name, Friend.id)
        ))
        balances = await receivables(db, owner)
        return [
            FriendView(id=row.id, name=row.name, archived=row.archived,
                       balances={currency: money(amount) for currency, amount in balances.get(row.id, {}).items()})
            for row in contacts
        ]

    async def create(self, db: AsyncSession, owner: UUID, payload: FriendCreate) -> FriendView:
        """Create a contact without creating a bill or a cash movement."""
        await lock_owner(db, owner)
        row = Friend(user_id=owner, name=payload.name)
        db.add(row)
        await db.flush()
        return FriendView(id=row.id, name=row.name, archived=False, balances={})

    async def edit(self, db: AsyncSession, owner: UUID, friend_id: UUID, payload: FriendEdit) -> FriendView:
        """Rename, archive, or restore an owned contact."""
        await lock_owner(db, owner)
        row = await db.scalar(select(Friend).where(Friend.id == friend_id, Friend.user_id == owner))
        if row is None:
            raise NotFoundException("Friend not found.", code="FRIEND_NOT_FOUND")
        if payload.name is not None:
            row.name = payload.name
        if payload.archived is not None:
            row.archived = payload.archived
        balance = (await receivables(db, owner)).get(row.id, {})
        return FriendView(id=row.id, name=row.name, archived=row.archived,
                          balances={currency: money(amount) for currency, amount in balance.items()})

    async def delete(self, db: AsyncSession, owner: UUID, friend_id: UUID) -> None:
        """Delete an unused friend; reject if referenced by any bill, settlement, or group."""
        await lock_owner(db, owner)
        row = await db.scalar(select(Friend).where(Friend.id == friend_id, Friend.user_id == owner))
        if row is None:
            raise NotFoundException("Friend not found.", code="FRIEND_NOT_FOUND")
        in_bill = await db.scalar(select(SplitMember.friend_id).where(SplitMember.friend_id == friend_id).limit(1))
        in_settlement = await db.scalar(select(Settlement.id).where(Settlement.friend_id == friend_id).limit(1))
        in_group = await db.scalar(
            select(SplitGroupMember.friend_id).where(SplitGroupMember.friend_id == friend_id).limit(1)
        )
        if in_bill is not None or in_settlement is not None or in_group is not None:
            raise ConflictException(
                "This friend has group memberships or split history. Archive them instead.",
                code="FRIEND_IN_USE",
            )
        await db.delete(row)
        await db.flush()
