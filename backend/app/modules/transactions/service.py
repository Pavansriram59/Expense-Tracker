"""Financial mutation orchestration and immutable audit history."""

import hashlib
import json
from datetime import UTC, datetime
from decimal import Decimal
from uuid import UUID

from pydantic import BaseModel
from sqlalchemy import delete, select, update
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import ConflictException
from app.modules.accounts.models import Account
from app.modules.ingestion.contracts import Facts, SourceMetadata
from app.modules.ingestion.repository import CandidateRepository, PendingCandidate
from app.modules.ingestion.service import ingest, manual
from app.modules.recurring import matching as recurring
from app.modules.recurring.models import ConfirmationAttempt, Occurrence
from app.modules.settlements.models import Settlement
from app.modules.split_expenses.models import SplitBill, SplitMember, SplitRevision
from app.modules.split_expenses.queries import guard_ledger_change
from app.modules.transactions.categorization import learn_category_rule
from app.modules.transactions.models import EditReceipt, LedgerAudit, Transaction
from app.modules.transactions.postings import apply_effects, lock_owner
from app.modules.transactions.queries import (
    owned_candidate,
    owned_transaction,
    transaction_view,
)
from app.modules.transactions.schemas import Draft, RevisionDraft, TransactionView


def fingerprint(data: BaseModel, *, exclude: set[str] | None = None) -> str:
    """Hash normalized wire values for safe retries without retaining duplicate content."""
    return hashlib.sha256(
        json.dumps(data.model_dump(mode="json", exclude=exclude), sort_keys=True).encode()
    ).hexdigest()


def require_version(expected: int, actual: int) -> None:
    """Reject edits that would overwrite a concurrent decision."""
    if expected != actual:
        raise ConflictException(
            "The record changed. Refresh before editing.", code="VERSION_CONFLICT"
        )


async def append_revision(
    db: AsyncSession,
    row: Transaction,
    operation: str,
    source_id: UUID | None = None,
) -> None:
    """Store a complete posting snapshot without exposing an idempotency key."""
    await db.flush()
    snapshot = TransactionView.model_validate(row).model_dump(
        mode="json", exclude={"audit", "sources"}
    )
    if source_id is not None:
        snapshot["source_id"] = str(source_id)
    db.add(
        LedgerAudit(
            transaction_id=row.id,
            version=row.version,
            operation=operation,
            recorded_at=datetime.now(UTC),
            snapshot=snapshot,
        )
    )
    await db.flush()


def draft_values(draft: Draft) -> dict:
    """Map validated draft fields to typed ORM values."""
    return draft.model_dump() | {"amount": Decimal(draft.amount)}


async def edit_receipt(
    db: AsyncSession, owner: UUID, target: UUID, key: str, digest: str
) -> EditReceipt | None:
    """Look up a successful edit under the owner lock and reject changed requests."""
    receipt = await db.get(EditReceipt, (owner, key))
    if receipt is not None and (receipt.transaction_id, receipt.request_hash) != (target, digest):
        raise ConflictException("Edit key already used.", code="IDEMPOTENCY_CONFLICT")
    return receipt


async def new_transaction(
    db: AsyncSession,
    owner: UUID,
    draft: Draft,
    original: Decimal,
    key: str | None = None,
    digest: str | None = None,
) -> Transaction:
    """Create the canonical posting in the same transaction as its balance effects."""
    await apply_effects(db, owner, replacement=draft)
    row = Transaction(
        user_id=owner,
        **draft_values(draft),
        original_amount=original,
        version=1,
        request_key=key,
        request_hash=digest,
    )
    db.add(row)
    await db.flush()
    return row


class TransactionService:
    """Coordinate idempotent ledger changes, provenance, and account positions."""

    async def create(
        self, db: AsyncSession, owner: UUID, draft: Draft, key: str, *, allow_separate: bool = False,
    ) -> TransactionView:
        """Post once for a client request and preserve the original manual observation."""
        await lock_owner(db, owner)
        digest = fingerprint(draft)
        existing = await db.scalar(
            select(Transaction).where(
                Transaction.user_id == owner,
                Transaction.request_key == key,
            )
        )
        if existing is not None:
            if existing.request_hash != digest:
                raise ConflictException(
                    "Posting key already used.", code="IDEMPOTENCY_CONFLICT"
                )
            return await transaction_view(db, existing)
        matches = [] if allow_separate else await recurring.draft_matches(db, owner, draft)
        exact = [match for match in matches if match.strong]
        if len(exact) > 1 or any(match.posting is not None for match in matches):
            raise ConflictException(
                "Review the matching recurring occurrence before recording a separate payment.",
                code="POTENTIAL_DUPLICATE",
            )
        row = await new_transaction(
            db, owner, draft, Decimal(draft.amount), key, digest
        )
        facts = Facts(
            amount=Decimal(draft.amount),
            currency=draft.currency,
            timestamp=draft.transaction_date,
            direction="credit" if draft.transaction_type == "INCOME" else "debit",
            account_reference=str(draft.account_id),
            merchant=draft.description,
        )
        source = await ingest(
            owner,
            manual,
            (facts, Decimal(1)),
            SourceMetadata(namespace="ledger", delivery_id=str(row.id)),
            CandidateRepository(db),
        )
        observation = await owned_candidate(db, owner, source)
        observation.transaction_id = row.id
        observation.status = "CONFIRMED"
        if exact:
            recurring.link(exact[0].occurrence, row)
        await append_revision(db, row, "CREATE", source)
        return await transaction_view(db, row)

    async def update(
        self,
        db: AsyncSession,
        owner: UUID,
        transaction_id: UUID,
        request: RevisionDraft,
        *,
        key: str | None = None,
    ) -> TransactionView:
        """Replace an active posting with its net delta; keep the observed amount."""
        await lock_owner(db, owner)
        digest = fingerprint(request)
        receipt = await edit_receipt(db, owner, transaction_id, key, digest) if key else None
        row = await owned_transaction(db, owner, transaction_id)
        if receipt is not None:
            return await transaction_view(db, row, applied_version=receipt.version)
        await self._apply_edit(db, owner, row, request)
        if key is not None:
            db.add(EditReceipt(
                user_id=owner, mutation_key=key, request_hash=digest,
                transaction_id=row.id, version=row.version,
            ))
        return await transaction_view(db, row)

    async def _apply_edit(
        self, db: AsyncSession, owner: UUID, row: Transaction, request: RevisionDraft
    ) -> None:
        require_version(request.version, row.version)
        draft = request.draft
        if row.voided_at is not None:
            raise ConflictException(
                "This transaction cannot be edited.", code="NOT_EDITABLE"
            )
        if (row.transaction_type, row.currency) != (
            draft.transaction_type,
            draft.currency,
        ):
            raise ConflictException(
                "Type and currency cannot be edited.", code="IMMUTABLE_POSTING"
            )
        await guard_ledger_change(
            db, row, financial_change=(
                row.amount != Decimal(draft.amount) or row.account_id != draft.account_id
                or row.transaction_date.replace(tzinfo=row.transaction_date.tzinfo or UTC) != draft.transaction_date
            ),
        )
        await recurring.guard_payment_edit(db, row, draft)
        previous_category = row.category
        await apply_effects(db, owner, previous=row, replacement=draft)
        for field, value in draft_values(draft).items():
            setattr(row, field, value)
        row.version += 1
        if draft.transaction_type != "TRANSFER" and draft.category and draft.category != previous_category:
            await learn_category_rule(db, owner, draft.transaction_type, draft.description, draft.category)
        await append_revision(db, row, "EDIT")

    async def void(
        self, db: AsyncSession, owner: UUID, transaction_id: UUID
    ) -> TransactionView:
        """Reverse the saved posting only once, retaining its own history."""
        await lock_owner(db, owner)
        row = await owned_transaction(db, owner, transaction_id)
        if row.voided_at is None:
            await guard_ledger_change(db, row, void=True)
            await apply_effects(db, owner, previous=row)
            row.voided_at = datetime.now(UTC)
            row.version += 1
            await append_revision(db, row, "VOID")
        return await transaction_view(db, row)

    async def delete_all(self, db: AsyncSession, owner: UUID) -> dict[str, int]:
        """Permanently delete all owner transactions, candidates, and linked splits for testing."""
        await lock_owner(db, owner)
        cand_ids = list(await db.scalars(
            select(PendingCandidate.id).where(PendingCandidate.owner_id == owner)
        ))
        tx_ids = list(await db.scalars(
            select(Transaction.id).where(Transaction.user_id == owner)
        ))
        bill_ids = list(await db.scalars(
            select(SplitBill.id).where(SplitBill.user_id == owner)
        ))
        if cand_ids:
            await db.execute(
                update(PendingCandidate)
                .where(PendingCandidate.owner_id == owner)
                .values(primary_candidate_id=None, transaction_id=None)
            )
            await db.execute(delete(PendingCandidate).where(PendingCandidate.owner_id == owner))
        if bill_ids:
            await db.execute(
                update(Settlement).where(Settlement.user_id == owner).values(reverses_id=None)
            )
            await db.execute(delete(Settlement).where(Settlement.user_id == owner))
            await db.execute(delete(SplitMember).where(SplitMember.split_id.in_(bill_ids)))
            await db.execute(delete(SplitRevision).where(SplitRevision.split_id.in_(bill_ids)))
            await db.execute(delete(SplitBill).where(SplitBill.user_id == owner))
        if tx_ids:
            await db.execute(
                update(Occurrence)
                .where(Occurrence.user_id == owner, Occurrence.transaction_id.in_(tx_ids))
                .values(transaction_id=None)
            )
            await db.execute(
                update(ConfirmationAttempt)
                .where(ConfirmationAttempt.transaction_id.in_(tx_ids))
                .values(transaction_id=None)
            )
            await db.execute(delete(EditReceipt).where(EditReceipt.user_id == owner))
            await db.execute(delete(LedgerAudit).where(LedgerAudit.transaction_id.in_(tx_ids)))
            await db.execute(delete(Transaction).where(Transaction.user_id == owner))
        await db.execute(
            update(Account)
            .where(Account.user_id == owner)
            .values(current_balance=Account.opening_balance)
        )
        await db.flush()
        return {"deleted_transactions": len(tx_ids), "deleted_candidates": len(cand_ids)}
