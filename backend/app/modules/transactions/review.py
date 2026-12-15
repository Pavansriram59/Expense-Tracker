"""Explicit review state machine over the existing ingestion queue."""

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
from app.modules.ingestion.contracts import NormalizedTransaction, SourceMetadata
from app.modules.ingestion.repository import CandidateRepository, PendingCandidate
from app.modules.ingestion.service import android_sms, gmail, ingest, manual
from app.modules.transactions.postings import lock_owner
from app.modules.transactions.queries import (
    candidate_view,
    owned_candidate,
    owned_transaction,
)
from app.modules.transactions.schemas import (
    CandidateCreate,
    CandidateView,
    Decision,
    Draft,
    RevisionDraft,
)
from app.modules.transactions.service import (
    append_revision,
    fingerprint,
    new_transaction,
    require_version,
)

ADAPTERS = {"MANUAL": manual, "SMS": android_sms, "GMAIL": gmail}


async def stage(
    db: AsyncSession, owner: UUID, request: CandidateCreate
) -> CandidateView:
    """Stage minimized facts with the shared source adapter and scoped delivery key."""
    if request.namespace == "ledger" or request.namespace.startswith("gmail:"):
        raise ValidationException("Reserved source namespace.")
    candidate_id = await ingest(
        owner,
        ADAPTERS[request.source],
        (request.facts, Decimal(request.confidence)),
        SourceMetadata(
            namespace=request.namespace,
            delivery_id=request.message_id,
            import_batch_id=request.import_batch_id,
        ),
        CandidateRepository(db),
    )
    return candidate_view(await owned_candidate(db, owner, candidate_id))


def pending(row: PendingCandidate, version: int) -> None:
    """Protect the immutable original and all terminal decisions."""
    require_version(version, row.version)
    if row.status != "PENDING":
        raise ConflictException("Candidate has been reviewed.", code="ALREADY_REVIEWED")


async def validate_review_draft(db: AsyncSession, owner: UUID, draft: Draft) -> None:
    """Review income and expenses against a real owned account."""
    if draft.transaction_type == "TRANSFER":
        raise ValidationException("A candidate cannot post a transfer.")
    account = await db.scalar(
        select(Account).where(Account.id == draft.account_id, Account.user_id == owner)
    )
    if account is None:
        raise NotFoundException("Account not found.", code="ACCOUNT_NOT_FOUND")
    if account.currency != draft.currency or account.archived_at is not None:
        raise ValidationException(
            "Select an active account with the matching currency."
        )


async def edit_candidate(
    db: AsyncSession,
    owner: UUID,
    candidate_id: UUID,
    request: RevisionDraft,
) -> CandidateView:
    """Save corrections separately; do not touch balances or the original facts."""
    await lock_owner(db, owner)
    row = await owned_candidate(db, owner, candidate_id)
    pending(row, request.version)
    require_payment(NormalizedTransaction.model_validate(row.facts))
    await validate_review_draft(db, owner, request.draft)
    row.reviewed_draft = request.draft.model_dump(mode="json")
    row.version += 1
    await db.flush()
    return candidate_view(row)


async def confirm(
    db: AsyncSession, row: PendingCandidate, chosen: Draft | None
) -> None:
    """Post the reviewed position while retaining the originally observed amount."""
    facts = NormalizedTransaction.model_validate(row.facts)
    require_payment(facts)
    if chosen is None:
        if row.reviewed_draft is None:
            raise ValidationException(
                "Review the candidate and select an account before confirming."
            )
        chosen = Draft.model_validate(row.reviewed_draft)
    await validate_review_draft(db, row.owner_id, chosen)
    posting = await new_transaction(db, row.owner_id, chosen, facts.amount)
    row.reviewed_draft = chosen.model_dump(mode="json")
    row.transaction_id = posting.id
    row.status = "CONFIRMED"
    await append_revision(db, posting, "CREATE", row.id)


async def attach(db: AsyncSession, row: PendingCandidate, target_id: UUID) -> None:
    """Attach an explicitly selected compatible observation without posting it again."""
    target = await owned_transaction(db, row.owner_id, target_id)
    facts = NormalizedTransaction.model_validate(row.facts)
    require_payment(facts)
    if facts.direction is None:
        raise ValidationException("An observation without a direction cannot be attached.")
    kind = "INCOME" if facts.direction == "credit" else "EXPENSE"
    reviewed = (
        Draft.model_validate(row.reviewed_draft)
        if row.reviewed_draft is not None
        else None
    )
    if (
        target.voided_at is not None
        or (target.transaction_type, target.currency, target.amount)
        != (kind, facts.currency, facts.amount)
        or (reviewed is not None and target.account_id != reviewed.account_id)
    ):
        raise ConflictException(
            "The selected transaction is not compatible.",
            code="INCOMPATIBLE_TRANSACTION",
        )
    row.transaction_id = target.id
    row.status = "DUPLICATE"
    target.version += 1
    await append_revision(db, target, "ATTACH_SOURCE", row.id)


def require_payment(facts: NormalizedTransaction) -> None:
    """Keep adjustments out of the ordinary income/expense posting path."""
    if facts.kind != "payment":
        raise ValidationException(
            "Refunds and reversals cannot be posted or attached as ordinary transactions.",
            code="ADJUSTMENT_REVIEW_REQUIRED",
        )


async def decide(
    db: AsyncSession, owner: UUID, candidate_id: UUID, request: Decision
) -> CandidateView:
    """Perform a terminal transition once, making exact retries harmless."""
    await lock_owner(db, owner)
    row = await owned_candidate(db, owner, candidate_id)
    digest = fingerprint(request)
    if row.decision_hash == digest:
        return candidate_view(row)
    pending(row, request.version)
    row.version += 1
    row.decision_hash = digest
    if request.action == "CONFIRM":
        await confirm(db, row, request.draft)
    elif request.transaction_id is not None:
        await attach(db, row, request.transaction_id)
    else:
        row.status = "REJECTED"
    await db.flush()
    return candidate_view(row)
