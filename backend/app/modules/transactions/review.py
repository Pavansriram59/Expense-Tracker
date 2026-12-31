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
from app.modules.finance_periods import ist_midnight
from app.modules.accounts.models import Account
from app.modules.ingestion.contracts import NormalizedTransaction, SourceMetadata
from app.modules.ingestion.repository import PendingCandidate
from app.modules.ingestion.service import android_sms, gmail, manual
from app.modules.recurring import matching as recurring
from app.modules.recurring.models import Occurrence
from app.modules.transactions.postings import lock_owner
from app.modules.transactions.queries import (
    candidate_views,
    owned_candidate,
    owned_transaction,
)
from app.modules.transactions.reconciliation import aliases, link_pending, opportunities, stage_observation
from app.modules.transactions.schemas import (
    CandidateCreate,
    CandidateMatch,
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
    await lock_owner(db, owner)
    row = await stage_observation(
        db,
        owner,
        ADAPTERS[request.source],
        (request.facts, Decimal(request.confidence)),
        SourceMetadata(
            namespace=request.namespace,
            delivery_id=request.message_id,
            import_batch_id=request.import_batch_id,
        ),
    )
    return (await candidate_views(db, owner, [row]))[0]


async def matches(db: AsyncSession, owner: UUID, candidate_id: UUID) -> list[CandidateMatch]:
    """Read only the current authenticated owner's review suggestions."""
    await lock_owner(db, owner)
    row = await owned_candidate(db, owner, candidate_id)
    imports = [item.view() for item in await opportunities(db, row)]
    expected = await recurring_options(db, row)
    strong = [item for item in expected if item.strong]
    if not imports and len(strong) == 1 and not any(item.posting for item in expected):
        return []  # Ordinary confirmation can associate this unique strong match.
    seen = {item.transaction_id for item in imports if item.transaction_id}
    for item in expected:
        if item.posting and item.posting.id in seen:
            continue
        occurrence = item.occurrence
        imports.append(CandidateMatch(
            candidate_id=occurrence.id, occurrence_id=occurrence.id,
            transaction_id=item.posting.id if item.posting else None, source="MANUAL",
            merchant=occurrence.snapshot["name"], timestamp=ist_midnight(occurrence.due_date),
            reasons=["RECURRING_PAYMENT"],
        ))
    return imports[:25]


async def recurring_options(db: AsyncSession, row: PendingCandidate) -> list[recurring.Match]:
    """Find expected and already-paid recurrence candidates for active imports."""
    if row.status != "PENDING" or row.source not in {"android_sms", "gmail"}:
        return []
    facts = NormalizedTransaction.model_validate(row.facts)
    return await recurring.import_matches(db, row.owner_id, facts)


async def select_occurrence(
    db: AsyncSession, row: PendingCandidate, draft: Draft, request: Decision,
) -> Occurrence | None:
    """Require a selected target when immutable facts do not establish a unique match."""
    if request.allow_separate:
        return None
    options = await recurring_options(db, row)
    if request.occurrence_id is not None:
        selected = next((option for option in options if option.occurrence.id == request.occurrence_id), None)
        if selected is None or selected.posting or not recurring.same_payment(selected.occurrence, draft):
            raise ConflictException("The selected recurring payment no longer matches.", code="MATCH_CHANGED")
        return selected.occurrence
    strong = [option for option in options if option.strong and recurring.same_payment(option.occurrence, draft)
              and option.occurrence.due_date == draft.transaction_date.date()]
    if len(strong) == 1 and not any(option.posting for option in options):
        return strong[0].occurrence
    if options:
        raise ConflictException("Review the possible recurring payments before confirming.", code="POTENTIAL_DUPLICATE")
    return None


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
    return (await candidate_views(db, owner, [row]))[0]


async def confirm(
    db: AsyncSession, row: PendingCandidate, request: Decision
) -> None:
    """Post the reviewed position while retaining the originally observed amount."""
    facts = NormalizedTransaction.model_validate(row.facts)
    require_payment(facts)
    chosen = request.draft
    if chosen is None:
        if row.reviewed_draft is None:
            raise ValidationException(
                "Review the candidate and select an account before confirming."
            )
        chosen = Draft.model_validate(row.reviewed_draft)
    await validate_review_draft(db, row.owner_id, chosen)
    occurrence = await select_occurrence(db, row, chosen, request)
    posting = await new_transaction(db, row.owner_id, chosen, facts.amount)
    if occurrence is not None:
        recurring.link(occurrence, posting)
    row.reviewed_draft = chosen.model_dump(mode="json")
    row.transaction_id = posting.id
    row.status = "CONFIRMED"
    await set_alias_outcome(db, row)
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
    compatible = (
        target.voided_at is None
        and (target.transaction_type, target.currency) == (kind, facts.currency)
        and (reviewed is None or target.account_id == reviewed.account_id)
    )
    if compatible and target.amount != facts.amount:
        compatible = any(
            item.posting is not None and item.posting.id == target.id
            and "POSTING_AMOUNT_DIFFERS" in item.match.reasons
            for item in await opportunities(db, row)
        )
    if not compatible:
        raise ConflictException(
            "The selected transaction is not compatible.",
            code="INCOMPATIBLE_TRANSACTION",
        )
    row.transaction_id = target.id
    row.status = "DUPLICATE"
    row.reconciliation = {"method": "USER", "reasons": ["POSTING_SELECTED"]}
    await set_alias_outcome(db, row)
    target.version += 1
    await append_revision(db, target, "ATTACH_SOURCE", row.id)


def require_payment(facts: NormalizedTransaction) -> None:
    """Keep adjustments out of the ordinary income/expense posting path."""
    if facts.kind != "payment":
        raise ValidationException(
            "Refunds and reversals cannot be posted or attached as ordinary transactions.",
            code="ADJUSTMENT_REVIEW_REQUIRED",
        )


async def set_alias_outcome(db: AsyncSession, row: PendingCandidate) -> None:
    """Propagate a primary review decision without mutating original source facts."""
    for alias in await aliases(db, row):
        alias.transaction_id = row.transaction_id
        if row.status == "REJECTED":
            alias.status = "REJECTED"
        alias.version += 1


async def decide(
    db: AsyncSession, owner: UUID, candidate_id: UUID, request: Decision
) -> CandidateView:
    """Perform a terminal transition once, making exact retries harmless."""
    await lock_owner(db, owner)
    row = await owned_candidate(db, owner, candidate_id)
    # Preserve replay hashes written by Phase 07A for unchanged requests.
    exclude = set()
    if request.other_candidate_id is None:
        exclude.add("other_candidate_id")
    if not request.allow_separate:
        exclude.add("allow_separate")
    if request.occurrence_id is None:
        exclude.add("occurrence_id")
    digest = fingerprint(request, exclude=exclude)
    if row.decision_hash == digest:
        return (await candidate_views(db, owner, [row]))[0]
    pending(row, request.version)
    if request.action != "LINK_CANDIDATE":
        row.version += 1
    row.decision_hash = digest
    if request.action == "CONFIRM":
        if not request.allow_separate and await opportunities(db, row):
            raise ConflictException(
                "Review possible duplicates or confirm this as a separate payment.", "POTENTIAL_DUPLICATE",
            )
        await confirm(db, row, request)
    elif request.transaction_id is not None:
        await attach(db, row, request.transaction_id)
    elif request.other_candidate_id is not None:
        await link_pending(db, row, request.other_candidate_id)
    else:
        row.status = "REJECTED"
        await set_alias_outcome(db, row)
    await db.flush()
    return (await candidate_views(db, owner, [row]))[0]
