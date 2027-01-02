"""Owner-scoped ledger queries and response assembly."""

from collections import defaultdict
from datetime import UTC
from decimal import Decimal
from uuid import UUID

from sqlalchemy import Select, func, or_, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import NotFoundException
from app.modules.ingestion.repository import PendingCandidate
from app.modules.split_expenses.models import SplitBill
from app.modules.transactions.models import LedgerAudit, Transaction
from app.modules.transactions.postings import lock_owner
from app.modules.transactions.schemas import (
    AuditView,
    CandidateView,
    Page,
    SourceView,
    TransactionFilters,
    TransactionView,
)

SOURCE_LABELS = {"manual": "MANUAL", "android_sms": "SMS", "gmail": "GMAIL"}


def source_view(row: PendingCandidate) -> SourceView:
    """Preserve the original normalized facts and scoped delivery metadata."""
    return SourceView(
        id=row.id,
        source=SOURCE_LABELS[row.source],
        namespace=row.namespace,
        message_id=row.delivery_id,
        import_batch_id=row.import_batch_id,
        facts=row.facts,
        transaction_id=row.transaction_id,
        primary_candidate_id=row.primary_candidate_id,
        reconciliation=row.reconciliation,
        created_at=row.created_at,
        updated_at=row.updated_at,
    )


def candidate_view(row: PendingCandidate, sources: list[SourceView] | None = None) -> CandidateView:
    """Combine the original observation with its current review state."""
    return CandidateView(
        **source_view(row).model_dump(),
        status=row.status,
        draft=row.reviewed_draft,
        version=row.version,
        sources=sources or [source_view(row)],
    )


async def candidate_views(
    db: AsyncSession, owner: UUID, rows: list[PendingCandidate],
) -> list[CandidateView]:
    """Read source groups for the entire requested page in two owner-scoped queries."""
    roots = {row.primary_candidate_id or row.id for row in rows}
    grouped: defaultdict[UUID, list[SourceView]] = defaultdict(list)
    if roots:
        sources = await db.scalars(select(PendingCandidate).where(
            PendingCandidate.owner_id == owner,
            or_(PendingCandidate.id.in_(roots), PendingCandidate.primary_candidate_id.in_(roots)),
        ).order_by(PendingCandidate.created_at, PendingCandidate.id))
        for source in sources:
            grouped[source.primary_candidate_id or source.id].append(source_view(source))
    posted = await sources_for(db, owner, list({row.transaction_id for row in rows if row.transaction_id}))
    return [candidate_view(row, posted[row.transaction_id] if row.transaction_id in posted
                           else grouped.get(row.primary_candidate_id or row.id)) for row in rows]


async def owned_transaction(
    db: AsyncSession, owner: UUID, transaction_id: UUID
) -> Transaction:
    """Return the caller's row without exposing another user's ledger."""
    row = await db.scalar(
        select(Transaction).where(
            Transaction.user_id == owner, Transaction.id == transaction_id
        )
    )
    if row is None:
        raise NotFoundException("Transaction not found.", code="TRANSACTION_NOT_FOUND")
    return row


async def sources_for(
    db: AsyncSession,
    owner: UUID,
    ids: list[UUID],
) -> dict[UUID, list[SourceView]]:
    """Fetch provenance for a whole page using one explicit query."""
    query = (
        select(PendingCandidate)
        .where(
            PendingCandidate.owner_id == owner,
            PendingCandidate.transaction_id.in_(ids),
        )
        .order_by(PendingCandidate.created_at, PendingCandidate.id)
    )
    grouped: defaultdict[UUID, list[SourceView]] = defaultdict(list)
    for row in await db.scalars(query):
        if row.transaction_id is not None:
            grouped[row.transaction_id].append(source_view(row))
    return grouped


async def personal_amounts_for(
    db: AsyncSession, owner: UUID, ids: list[UUID],
) -> dict[UUID, Decimal]:
    """Fetch personal split shares for a page using one owner-scoped query."""
    if not ids:
        return {}
    rows = await db.execute(
        select(SplitBill.transaction_id, SplitBill.personal_amount).where(
            SplitBill.user_id == owner,
            SplitBill.transaction_id.in_(ids),
        )
    )
    return {transaction_id: share for transaction_id, share in rows}


def _needs_check(sources: list[SourceView]) -> bool:
    return any(
        src.reconciliation is not None and "LOW_CONFIDENCE" in src.reconciliation.reasons
        for src in sources
    )


async def transaction_view(
    db: AsyncSession, row: Transaction, *, applied_version: int | None = None
) -> TransactionView:
    """Read the live posting or acknowledge a specific immutable revision."""
    revisions = list(await db.scalars(
        select(LedgerAudit)
        .where(
            LedgerAudit.transaction_id == row.id,
            LedgerAudit.version <= (row.version if applied_version is None else applied_version),
        )
        .order_by(LedgerAudit.version)
    ))
    posting = row if applied_version is None else revisions[-1].snapshot
    shares = await personal_amounts_for(db, row.user_id, [row.id])
    linked_sources = (await sources_for(db, row.user_id, [row.id])).get(row.id, [])
    return TransactionView.model_validate(posting).model_copy(
        update={
            "personal_amount": shares.get(row.id),
            "needs_check": _needs_check(linked_sources),
            "sources": linked_sources,
            "audit": [AuditView.model_validate(item) for item in revisions],
        }
    )


def filtered(owner: UUID, filters: TransactionFilters) -> Select[tuple[Transaction]]:
    """Build the requested filters without treating search special characters as wildcards."""
    row = Transaction
    query = select(row).where(row.user_id == owner)
    if not filters.include_voided:
        query = query.where(row.voided_at.is_(None))
    if filters.q:
        query = query.where(
            or_(
                row.description.icontains(filters.q, autoescape=True),
                row.notes.icontains(filters.q, autoescape=True),
            )
        )
    if filters.account_id:
        query = query.where(
            or_(
                row.account_id == filters.account_id,
                row.to_account_id == filters.account_id,
            )
        )
    if filters.category:
        query = query.where(func.lower(row.category) == filters.category.lower())
    if filters.type:
        query = query.where(row.transaction_type == filters.type)
    if filters.source:
        source = next(key for key, label in SOURCE_LABELS.items() if label == filters.source)
        observation = select(PendingCandidate.id).where(
            PendingCandidate.owner_id == owner, PendingCandidate.transaction_id == row.id,
            PendingCandidate.source == source,
        )
        query = query.where(observation.exists())
    if filters.date_from:
        query = query.where(row.transaction_date >= filters.date_from.astimezone(UTC))
    if filters.date_to:
        query = query.where(row.transaction_date <= filters.date_to.astimezone(UTC))
    if filters.min_amount:
        query = query.where(row.amount >= Decimal(filters.min_amount))
    if filters.max_amount:
        query = query.where(row.amount <= Decimal(filters.max_amount))
    return query


async def list_transactions(
    db: AsyncSession,
    owner: UUID,
    filters: TransactionFilters,
) -> Page[TransactionView]:
    """Return a stable filtered page of wire-ready transactions."""
    query = filtered(owner, filters).order_by(
        Transaction.transaction_date.desc(), Transaction.id.desc()
    )
    rows = list(
        await db.scalars(
            query.offset((filters.page - 1) * filters.limit).limit(filters.limit + 1)
        )
    )
    entries = rows[: filters.limit]
    ids = [row.id for row in entries]
    grouped = await sources_for(db, owner, ids)
    shares = await personal_amounts_for(db, owner, ids)
    return Page(
        items=[
            TransactionView.model_validate(row).model_copy(
                update={
                    "personal_amount": shares.get(row.id),
                    "needs_check": _needs_check(grouped.get(row.id, [])),
                    "sources": grouped.get(row.id, []),
                }
            )
            for row in entries
        ],
        page=filters.page,
        limit=filters.limit,
        has_more=len(rows) > filters.limit,
    )


async def owned_candidate(
    db: AsyncSession, owner: UUID, candidate_id: UUID
) -> PendingCandidate:
    """Retrieve one candidate without leaking foreign delivery data."""
    row = await db.scalar(
        select(PendingCandidate).where(
            PendingCandidate.owner_id == owner,
            PendingCandidate.id == candidate_id,
        )
    )
    if row is None:
        raise NotFoundException("Candidate not found.", code="CANDIDATE_NOT_FOUND")
    return row


async def list_candidates(
    db: AsyncSession,
    owner: UUID,
    status: str,
    page: int,
    limit: int,
) -> Page[CandidateView]:
    """List one review state, newest first."""
    await lock_owner(db, owner, read=True)
    query = (
        select(PendingCandidate)
        .where(
            PendingCandidate.owner_id == owner,
            PendingCandidate.status == status,
        )
        .order_by(PendingCandidate.created_at.desc(), PendingCandidate.id.desc())
    )
    rows = list(await db.scalars(query.offset((page - 1) * limit).limit(limit + 1)))
    return Page(
        items=await candidate_views(db, owner, rows[:limit]),
        page=page,
        limit=limit,
        has_more=len(rows) > limit,
    )
