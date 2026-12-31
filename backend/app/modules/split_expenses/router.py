"""Split allocation and private friend endpoints."""

from uuid import UUID

from fastapi import APIRouter

from app.modules.accounts.router import Database, Owner
from app.modules.settlements.models import Settlement
from app.modules.settlements.schemas import CashEventView, Refund, RequestKey
from app.modules.settlements.service import SettlementService
from app.modules.split_expenses.friends import FriendService
from app.modules.split_expenses.groups import SplitGroupService
from app.modules.split_expenses.queries import list_splits
from app.modules.split_expenses.schemas import (
    FriendCreate,
    FriendEdit,
    FriendView,
    SplitCreate,
    SplitEdit,
    SplitGroupCreate,
    SplitGroupEdit,
    SplitGroupMemberInput,
    SplitGroupView,
    SplitView,
)
from app.modules.split_expenses.service import SplitExpenseService

router = APIRouter()
friends_router = APIRouter()
groups_router = APIRouter()
service = SplitExpenseService()
friends = FriendService()
groups = SplitGroupService()


@router.get("/status")
async def get_split_expenses_status() -> dict[str, str | bool]:
    """Report module readiness."""
    return {"module": "split_expenses", "status": "active", "ready": True}


@friends_router.get("")
async def get_friends(owner: Owner, db: Database) -> list[FriendView]:
    """List owned friends and balances."""
    return await friends.list_owned(db, owner.id)


@friends_router.post("", status_code=201)
async def create_friend(payload: FriendCreate, owner: Owner, db: Database) -> FriendView:
    """Create a friend."""
    return await friends.create(db, owner.id, payload)


@friends_router.patch("/{friend_id}")
async def edit_friend(friend_id: UUID, payload: FriendEdit, owner: Owner, db: Database) -> FriendView:
    """Rename, archive, or restore a friend."""
    return await friends.edit(db, owner.id, friend_id, payload)


@friends_router.delete("/{friend_id}", status_code=204)
async def delete_friend(friend_id: UUID, owner: Owner, db: Database) -> None:
    """Delete an unused friend; archive instead if referenced by split history."""
    await friends.delete(db, owner.id, friend_id)


@router.get("")
async def get_splits(owner: Owner, db: Database) -> list[SplitView]:
    """Read allocations, including voided historical entries."""
    return await list_splits(db, owner.id)


@router.post("", status_code=201)
async def create_split(payload: SplitCreate, owner: Owner, db: Database) -> SplitView:
    """Allocate a posted expense."""
    return await service.create(db, owner.id, payload)


@router.patch("/{split_id}")
async def edit_split(split_id: UUID, payload: SplitEdit, owner: Owner, db: Database) -> SplitView:
    """Correct a split allocation."""
    return await service.edit(db, owner.id, split_id, payload)


@router.post("/{split_id}/refunds", status_code=201, response_model=CashEventView)
async def refund_split(split_id: UUID, payload: Refund, key: RequestKey, owner: Owner, db: Database) -> Settlement:
    """Record a merchant refund against a split payment."""
    return await SettlementService().refund(db, owner.id, split_id, key, payload)


@groups_router.get("")
async def get_split_groups(owner: Owner, db: Database) -> list[SplitGroupView]:
    """List owned split groups with server-computed totals and status."""
    return await groups.list_owned(db, owner.id)


@groups_router.post("", status_code=201)
async def create_split_group(payload: SplitGroupCreate, owner: Owner, db: Database) -> SplitGroupView:
    """Create a split group."""
    return await groups.create(db, owner.id, payload)


@groups_router.patch("/{group_id}")
async def edit_split_group(group_id: UUID, payload: SplitGroupEdit, owner: Owner, db: Database) -> SplitGroupView:
    """Rename, update description, archive, or restore a split group."""
    return await groups.edit(db, owner.id, group_id, payload)


@groups_router.post("/{group_id}/members")
async def add_split_group_member(
    group_id: UUID, payload: SplitGroupMemberInput, owner: Owner, db: Database,
) -> SplitGroupView:
    """Add an owned active friend to a split group."""
    return await groups.add_member(db, owner.id, group_id, payload.friend_id)


@groups_router.delete("/{group_id}/members/{friend_id}")
async def remove_split_group_member(group_id: UUID, friend_id: UUID, owner: Owner, db: Database) -> SplitGroupView:
    """Remove a friend from a split group if they have no outstanding debt in it."""
    return await groups.remove_member(db, owner.id, group_id, friend_id)


@groups_router.delete("/{group_id}", status_code=204)
async def delete_split_group(group_id: UUID, owner: Owner, db: Database) -> None:
    """Delete an empty split group without deleting its friend records."""
    await groups.delete(db, owner.id, group_id)
