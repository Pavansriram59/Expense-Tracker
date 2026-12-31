"""Split group lifecycle, member guards, and server-computed summaries."""

from collections import defaultdict
from datetime import datetime, timezone
from decimal import Decimal
from uuid import UUID

from sqlalchemy import delete, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import ConflictException, NotFoundException, ValidationException
from app.modules.settlements.models import Settlement
from app.modules.split_expenses.models import SplitBill, SplitGroup, SplitGroupMember, SplitMember
from app.modules.split_expenses.queries import list_splits
from app.modules.split_expenses.schemas import (
    GroupStatus,
    SplitGroupCreate,
    SplitGroupEdit,
    SplitGroupView,
    SplitView,
    money,
)
from app.modules.split_expenses.service import validate_friends
from app.modules.transactions.models import Transaction
from app.modules.transactions.postings import lock_owner
from app.modules.transactions.service import require_version


def _utc(value: datetime | None) -> datetime | None:
    """Normalize timestamps to timezone-aware UTC."""
    if value is None:
        return None
    if value.tzinfo is None:
        return value.replace(tzinfo=timezone.utc)
    return value.astimezone(timezone.utc)


def compute_group_summary(
    bills: list[SplitView],
    settled_times: dict[UUID, datetime],
) -> tuple[GroupStatus, dict[str, str], dict[str, str], datetime | None]:
    """Compute status, currency totals, and settled_at from non-voided bills."""
    active_bills = [bill for bill in bills if not bill.voided]
    if not active_bills:
        return "empty", {}, {}, None

    gross_by_currency: dict[str, Decimal] = defaultdict(lambda: Decimal("0.00"))
    outstanding_by_currency: dict[str, Decimal] = defaultdict(lambda: Decimal("0.00"))
    for bill in active_bills:
        net_gross = Decimal(bill.gross_amount) - Decimal(bill.refunded_amount)
        gross_by_currency[bill.currency] += net_gross
        bill_outstanding = sum((Decimal(share.outstanding_amount) for share in bill.shares), Decimal("0.00"))
        outstanding_by_currency[bill.currency] += bill_outstanding

    gross_out = {cur: money(gross_by_currency[cur]) for cur in sorted(gross_by_currency)}
    outstanding_out = {cur: money(outstanding_by_currency[cur]) for cur in sorted(outstanding_by_currency)}
    if all(amount == Decimal("0.00") for amount in outstanding_by_currency.values()):
        timestamps = [_utc(settled_times.get(bill.id)) for bill in active_bills]
        valid = [stamp for stamp in timestamps if stamp is not None]
        return "settled", gross_out, outstanding_out, max(valid) if valid else None
    return "active", gross_out, outstanding_out, None


async def validate_group_for_split(
    db: AsyncSession,
    owner: UUID,
    group_id: UUID,
    friend_ids: set[UUID],
    *,
    existing_group_id: UUID | None = None,
) -> SplitGroup:
    """Ensure the group belongs to owner, is active for new links, and contains all split friends."""
    group = await db.scalar(select(SplitGroup).where(SplitGroup.id == group_id, SplitGroup.user_id == owner))
    if group is None:
        raise NotFoundException("Split group not found.", code="GROUP_NOT_FOUND")
    if group.archived and existing_group_id != group.id:
        raise ConflictException("Restore archived groups before adding expenses.", code="GROUP_ARCHIVED")
    members = set(await db.scalars(
        select(SplitGroupMember.friend_id).where(SplitGroupMember.group_id == group.id)
    ))
    missing = friend_ids - members
    if missing:
        raise ValidationException(
            "All split friends must be members of the selected group.",
            code="MEMBER_NOT_IN_GROUP",
        )
    return group


class SplitGroupService:
    """Manage owner-scoped split groups without client-computed balances."""

    async def list_owned(self, db: AsyncSession, owner: UUID) -> list[SplitGroupView]:
        """Return all owned groups with dynamically computed summaries."""
        await lock_owner(db, owner, read=True)
        groups = list(await db.scalars(
            select(SplitGroup).where(SplitGroup.user_id == owner).order_by(SplitGroup.created_at.desc(), SplitGroup.id)
        ))
        if not groups:
            return []
        group_ids = [group.id for group in groups]
        members_by_group = await self._load_members(db, group_ids)
        splits_by_group: dict[UUID, list[SplitView]] = defaultdict(list)
        all_splits = await list_splits(db, owner)
        bill_updated: dict[UUID, datetime] = {}
        for view in all_splits:
            if view.group_id is not None:
                splits_by_group[view.group_id].append(view)
        if splits_by_group:
            grouped_bill_ids = [view.id for views in splits_by_group.values() for view in views]
            bill_rows = await db.execute(
                select(SplitBill.id, SplitBill.updated_at).where(SplitBill.id.in_(grouped_bill_ids))
            )
            bill_updated = {bid: _utc(updated) or datetime.now(timezone.utc) for bid, updated in bill_rows}
        settled_times = await self._latest_settlement_times(db, owner, list(bill_updated.keys()), bill_updated)
        return [
            self._build_view(group, members_by_group[group.id], splits_by_group[group.id], settled_times)
            for group in groups
        ]

    async def create(self, db: AsyncSession, owner: UUID, payload: SplitGroupCreate) -> SplitGroupView:
        """Create a split group and optionally attach owned active friends."""
        await lock_owner(db, owner)
        unique_members = list(dict.fromkeys(payload.member_ids))
        if unique_members:
            await validate_friends(db, owner, set(unique_members))
        group = SplitGroup(
            user_id=owner,
            name=payload.name,
            description=payload.description or None,
        )
        db.add(group)
        await db.flush()
        for friend_id in unique_members:
            db.add(SplitGroupMember(group_id=group.id, friend_id=friend_id))
        await db.flush()
        return await self._single_view(db, owner, group)

    async def edit(self, db: AsyncSession, owner: UUID, group_id: UUID, payload: SplitGroupEdit) -> SplitGroupView:
        """Update group metadata or archive state with optimistic concurrency."""
        await lock_owner(db, owner)
        group = await self._owned_group(db, owner, group_id)
        require_version(payload.version, group.version)
        if payload.name is not None:
            group.name = payload.name
        if "description" in payload.model_fields_set:
            group.description = payload.description or None
        if payload.archived is not None:
            group.archived = payload.archived
        group.version += 1
        await db.flush()
        return await self._single_view(db, owner, group)

    async def add_member(self, db: AsyncSession, owner: UUID, group_id: UUID, friend_id: UUID) -> SplitGroupView:
        """Add an owned active friend to a group idempotently."""
        await lock_owner(db, owner)
        group = await self._owned_group(db, owner, group_id)
        existing = await db.get(SplitGroupMember, (group.id, friend_id))
        if existing is None:
            await validate_friends(db, owner, {friend_id})
            db.add(SplitGroupMember(group_id=group.id, friend_id=friend_id))
            await db.flush()
        return await self._single_view(db, owner, group)

    async def remove_member(self, db: AsyncSession, owner: UUID, group_id: UUID, friend_id: UUID) -> SplitGroupView:
        """Remove a friend if they hold no outstanding debt on non-voided bills in this group."""
        await lock_owner(db, owner)
        group = await self._owned_group(db, owner, group_id)
        existing = await db.get(SplitGroupMember, (group.id, friend_id))
        if existing is None:
            raise NotFoundException("Group member not found.", code="GROUP_MEMBER_NOT_FOUND")
        outstanding = await db.scalar(
            select(SplitMember.friend_id)
            .join(SplitBill, SplitBill.id == SplitMember.split_id)
            .join(Transaction, Transaction.id == SplitBill.transaction_id)
            .where(
                SplitBill.user_id == owner,
                SplitBill.group_id == group.id,
                Transaction.user_id == owner,
                Transaction.voided_at.is_(None),
                SplitMember.friend_id == friend_id,
                SplitMember.amount > SplitMember.settled_amount,
            )
            .limit(1)
        )
        if outstanding is not None:
            raise ConflictException(
                "Settle this member's outstanding shares in the group before removing them.",
                code="GROUP_MEMBER_HAS_DEBT",
            )
        await db.delete(existing)
        await db.flush()
        return await self._single_view(db, owner, group)

    async def delete(self, db: AsyncSession, owner: UUID, group_id: UUID) -> None:
        """Delete a group with no linked split bills and remove its membership rows."""
        await lock_owner(db, owner)
        group = await self._owned_group(db, owner, group_id)
        linked_bill = await db.scalar(
            select(SplitBill.id).where(SplitBill.group_id == group.id, SplitBill.user_id == owner).limit(1)
        )
        if linked_bill is not None:
            raise ConflictException(
                "This group has linked split bills. Archive the group or unlink its bills before deleting.",
                code="GROUP_HAS_BILLS",
            )
        await db.execute(delete(SplitGroupMember).where(SplitGroupMember.group_id == group.id))
        await db.delete(group)
        await db.flush()

    async def _owned_group(self, db: AsyncSession, owner: UUID, group_id: UUID) -> SplitGroup:
        group = await db.scalar(select(SplitGroup).where(SplitGroup.id == group_id, SplitGroup.user_id == owner))
        if group is None:
            raise NotFoundException("Split group not found.", code="GROUP_NOT_FOUND")
        return group

    async def _single_view(self, db: AsyncSession, owner: UUID, group: SplitGroup) -> SplitGroupView:
        members = (await self._load_members(db, [group.id]))[group.id]
        group_splits = [view for view in await list_splits(db, owner) if view.group_id == group.id]
        bill_updated: dict[UUID, datetime] = {}
        if group_splits:
            ids = [view.id for view in group_splits]
            rows = await db.execute(select(SplitBill.id, SplitBill.updated_at).where(SplitBill.id.in_(ids)))
            bill_updated = {bid: _utc(updated) or datetime.now(timezone.utc) for bid, updated in rows}
        settled_times = await self._latest_settlement_times(db, owner, list(bill_updated.keys()), bill_updated)
        return self._build_view(group, members, group_splits, settled_times)

    async def _load_members(self, db: AsyncSession, group_ids: list[UUID]) -> dict[UUID, list[UUID]]:
        rows = await db.execute(
            select(SplitGroupMember.group_id, SplitGroupMember.friend_id)
            .where(SplitGroupMember.group_id.in_(group_ids))
            .order_by(SplitGroupMember.friend_id)
        )
        grouped: dict[UUID, list[UUID]] = defaultdict(list)
        for gid, fid in rows:
            grouped[gid].append(fid)
        return grouped

    async def _latest_settlement_times(
        self,
        db: AsyncSession,
        owner: UUID,
        bill_ids: list[UUID],
        fallback: dict[UUID, datetime],
    ) -> dict[UUID, datetime]:
        if not bill_ids:
            return {}
        events = list(await db.scalars(
            select(Settlement).where(Settlement.user_id == owner, Settlement.split_id.in_(bill_ids))
        ))
        reversed_ids = {event.reverses_id for event in events if event.reverses_id is not None}
        latest: dict[UUID, datetime] = dict(fallback)
        event_latest: dict[UUID, datetime] = {}
        for event in events:
            if event.kind in ("RECEIPT", "REFUND") and event.id not in reversed_ids:
                stamp = _utc(event.created_at)
                if stamp is not None and (event.split_id not in event_latest or stamp > event_latest[event.split_id]):
                    event_latest[event.split_id] = stamp
        latest.update(event_latest)
        return latest

    @staticmethod
    def _build_view(
        group: SplitGroup,
        member_ids: list[UUID],
        bills: list[SplitView],
        settled_times: dict[UUID, datetime],
    ) -> SplitGroupView:
        status, gross, outstanding, settled_at = compute_group_summary(bills, settled_times)
        return SplitGroupView(
            id=group.id,
            name=group.name,
            description=group.description,
            archived=group.archived,
            version=group.version,
            member_ids=member_ids,
            bill_ids=[bill.id for bill in bills],
            total_gross=gross,
            total_outstanding=outstanding,
            status=status,
            settled_at=settled_at,
            created_at=_utc(group.created_at) or datetime.now(timezone.utc),
            updated_at=_utc(group.updated_at) or datetime.now(timezone.utc),
        )
