"""Reconcile existing pending observations under the same owner transaction lock."""

from dataclasses import dataclass, replace
from decimal import Decimal
from typing import Literal
from uuid import UUID

from sqlalchemy import Numeric, cast, or_, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import get_settings
from app.core.exceptions import ConflictException
from app.modules.accounts.models import Account
from app.modules.accounts.service import ensure_suffix_account
from app.modules.finance_periods import IST
from app.modules.ingestion.contracts import (
    NormalizedTransaction, ObservationFacts, SourceMetadata, normalize,
)
from app.modules.ingestion.repository import CandidateRepository, PendingCandidate
from app.modules.ingestion.service import StructuredAdapter
from app.modules.recurring import matching as recurring
from app.modules.transactions.categorization import resolve_category
from app.modules.transactions.models import Transaction
from app.modules.transactions.queries import SOURCE_LABELS, owned_candidate, owned_transaction
from app.modules.transactions.reconciliation_rules import IMPORT_SOURCES, Match, classify
from app.modules.transactions.schemas import CandidateMatch, Draft
from app.modules.transactions.service import append_revision, new_transaction


@dataclass
class Opportunity:
    """The opposite source, the selected primary and any canonical posting."""

    peer: PendingCandidate
    primary: PendingCandidate
    posting: Transaction | None
    match: Match

    def view(self) -> CandidateMatch:
        """Summarize a match without exposing delivery IDs or account identifiers."""
        facts = NormalizedTransaction.model_validate(self.peer.facts)
        return CandidateMatch(
            candidate_id=self.primary.id,
            transaction_id=self.posting.id if self.posting else None,
            source=SOURCE_LABELS[self.peer.source],
            merchant=facts.merchant, timestamp=facts.timestamp, reasons=list(self.match.reasons),
        )


async def stage_observation(
    db: AsyncSession, owner: UUID, adapter: StructuredAdapter,
    payload: tuple[ObservationFacts, Decimal], metadata: SourceMetadata,
    repository: CandidateRepository | None = None,
) -> PendingCandidate:
    """Stage, deduplicate, and auto-post safe observations; exact deliveries are read-only replays."""
    store = repository or CandidateRepository(db)
    row, inserted = await store.stage_with_outcome(owner, metadata, normalize(adapter, payload))
    if inserted and row.source in IMPORT_SOURCES:
        matches = await opportunities(db, row)
        if len(matches) == 1 and matches[0].match.level == "HIGH_CONFIDENCE":
            choice = matches[0]
            await link(db, row, choice.primary, choice.posting, "AUTOMATIC", choice.match.reasons)
        elif not matches:
            await _maybe_auto_post(db, row)
    return row


async def _resolve_auto_post_account(
    db: AsyncSession, owner: UUID, facts: NormalizedTransaction,
) -> Account | None:
    """Match an observation suffix to exactly one active owned account in the same currency."""
    if not facts.account_reference:
        return None
    matches = list(await db.scalars(select(Account).where(
        Account.user_id == owner,
        Account.currency == facts.currency,
        Account.archived_at.is_(None),
        Account.account_number_suffix == facts.account_reference,
    ).limit(2)))
    return matches[0] if len(matches) == 1 else None


async def _maybe_auto_post(db: AsyncSession, row: PendingCandidate) -> None:
    """Auto-post structurally valid independent payments; flag low-confidence rows for review."""
    facts = NormalizedTransaction.model_validate(row.facts)
    threshold = Decimal(str(get_settings().AUTO_POST_MIN_CONFIDENCE))
    if (
        row.status != "PENDING"
        or facts.kind != "payment"
        or facts.direction not in {"debit", "credit"}
        or facts.amount <= 0
        or facts.timestamp is None
    ):
        return
    await ensure_suffix_account(db, row.owner_id, facts.currency, facts.account_reference)
    account = await _resolve_auto_post_account(db, row.owner_id, facts)
    if account is None:
        return
    tx_type = "EXPENSE" if facts.direction == "debit" else "INCOME"
    category, _ = await resolve_category(db, row.owner_id, tx_type, facts.merchant)
    draft = Draft(
        transaction_type=tx_type,
        account_id=account.id,
        amount=f"{facts.amount:.2f}",
        currency=facts.currency,
        transaction_date=facts.timestamp,
        category=category,
        description=facts.merchant,
    )
    recurring_options = await recurring.import_matches(db, row.owner_id, facts)
    strong = [
        item for item in recurring_options
        if item.strong and recurring.same_payment(item.occurrence, draft)
        and item.occurrence.due_date == draft.transaction_date.astimezone(IST).date()
    ]
    if recurring_options and (len(strong) != 1 or any(item.posting for item in recurring_options)):
        return
    reasons = ["AUTO_POSTED"]
    if facts.parse_confidence < threshold:
        reasons.append("LOW_CONFIDENCE")
    posting = await new_transaction(db, row.owner_id, draft, facts.amount)
    if strong:
        recurring.link(strong[0].occurrence, posting)
    row.reviewed_draft = draft.model_dump(mode="json")
    row.transaction_id = posting.id
    row.status = "CONFIRMED"
    row.reconciliation = {"method": "AUTOMATIC", "reasons": reasons}
    row.version += 1
    await append_revision(db, posting, "CREATE", row.id)


async def aliases(db: AsyncSession, row: PendingCandidate) -> list[PendingCandidate]:
    """Load the owner's secondary observations without crossing into other groups."""
    return list(await db.scalars(select(PendingCandidate).where(
        PendingCandidate.owner_id == row.owner_id, PendingCandidate.primary_candidate_id == row.id,
    ).order_by(PendingCandidate.id)))


async def _already_has_source(
    db: AsyncSession, row: PendingCandidate, primary: PendingCandidate, posting: Transaction | None,
) -> bool:
    if primary.source == row.source:
        return True
    scope = [PendingCandidate.primary_candidate_id == primary.id]
    if posting is not None:
        scope.append(PendingCandidate.transaction_id == posting.id)
    return await db.scalar(select(PendingCandidate.id).where(
        PendingCandidate.owner_id == row.owner_id, PendingCandidate.source == row.source,
        or_(*scope),
    ).limit(1)) is not None


async def _target(
    db: AsyncSession, row: PendingCandidate, peer: PendingCandidate, facts: NormalizedTransaction, match: Match,
) -> Opportunity | None:
    primary = await owned_candidate(db, row.owner_id, peer.primary_candidate_id) if peer.primary_candidate_id else peer
    if primary.id == row.id or primary.status == "REJECTED":
        return None
    posting = await owned_transaction(db, row.owner_id, peer.transaction_id) if peer.transaction_id else None
    if primary.status != "PENDING" and posting is None:
        return None
    kind = "EXPENSE" if facts.direction == "debit" else "INCOME"
    draft = Draft.model_validate(primary.reviewed_draft) if primary.reviewed_draft else None
    current = posting or draft
    if current is not None and (current.transaction_type, current.currency) != (kind, facts.currency):
        return None
    if posting is not None and posting.voided_at is not None:
        return None
    email = row if row.source == "gmail" else peer
    if match.level == "HIGH_CONFIDENCE" and not email.namespace.startswith("gmail:"):
        match = Match("POTENTIAL", (*match.reasons, "UNVERIFIED_MAIL_SOURCE"))
    if match.level == "HIGH_CONFIDENCE" and current is not None:
        suffix = await db.scalar(select(Account.account_number_suffix).where(
            Account.id == current.account_id, Account.user_id == row.owner_id,
        ))
        if suffix and suffix != facts.account_reference:
            match = Match("POTENTIAL", (*match.reasons, "POSTING_ACCOUNT_DIFFERS"))
    if current is not None and Decimal(current.amount) != facts.amount:
        if match.level != "HIGH_CONFIDENCE":
            return None
        # The two original observations still match. Never auto-link to a corrected amount.
        match = Match("POTENTIAL", (*match.reasons, "POSTING_AMOUNT_DIFFERS"))
    if match.level == "HIGH_CONFIDENCE" and await _already_has_source(db, row, primary, posting):
        match = Match("POTENTIAL", (*match.reasons, "SOURCE_ALREADY_PRESENT"))
    return Opportunity(peer, primary, posting, match)


async def opportunities(db: AsyncSession, row: PendingCandidate) -> list[Opportunity]:
    """Find distinct opposite-source targets and downgrade ambiguous strong matches."""
    facts = NormalizedTransaction.model_validate(row.facts)
    if row.status != "PENDING" or row.source not in IMPORT_SOURCES or facts.kind != "payment":
        return []
    settings = get_settings()
    high = settings.RECONCILIATION_HIGH_SECONDS
    review = max(high, settings.RECONCILIATION_REVIEW_SECONDS)
    query = select(PendingCandidate).where(
        PendingCandidate.owner_id == row.owner_id,
        PendingCandidate.source.in_(IMPORT_SOURCES - {row.source}),
        PendingCandidate.status.in_(("PENDING", "CONFIRMED", "DUPLICATE")),
        PendingCandidate.facts["currency"].as_string() == facts.currency,
        cast(PendingCandidate.facts["amount"].as_string(), Numeric) == facts.amount,
    ).order_by(PendingCandidate.id)
    found: dict[UUID, Opportunity] = {}
    for peer in await db.scalars(query):
        match = classify(facts, NormalizedTransaction.model_validate(peer.facts), high, review)
        if match.level == "INDEPENDENT":
            continue
        choice = await _target(db, row, peer, facts, match)
        if choice is not None:
            target = choice.posting.id if choice.posting else choice.primary.id
            if target not in found or choice.match.level == "HIGH_CONFIDENCE":
                found[target] = choice
    if len(found) > 1:
        return [
            replace(choice, match=Match("POTENTIAL", (*choice.match.reasons, "MULTIPLE_TARGETS")))
            for choice in found.values()
        ]
    return list(found.values())


async def link(
    db: AsyncSession, row: PendingCandidate, primary: PendingCandidate, posting: Transaction | None,
    method: Literal["AUTOMATIC", "USER"], reasons: tuple[str, ...],
) -> None:
    """Join two observations without posting, retaining all original facts."""
    for member in [row, *await aliases(db, row)]:
        member.primary_candidate_id = primary.id
        member.transaction_id = posting.id if posting is not None else None
        member.status = "DUPLICATE"
        member.version += 1
    row.reconciliation = {"method": method, "reasons": list(reasons)}
    primary.version += 1
    if posting is not None:
        posting.version += 1
        await append_revision(db, posting, "ATTACH_SOURCE", row.id)
    await db.flush()


async def link_pending(db: AsyncSession, row: PendingCandidate, other: UUID) -> None:
    """Apply an explicit link only while the selected pending target remains compatible."""
    await owned_candidate(db, row.owner_id, other)
    choice = next((item for item in await opportunities(db, row) if item.primary.id == other), None)
    if choice is None or choice.posting is not None:
        raise ConflictException("The selected pending observation is no longer a match.", "MATCH_CHANGED")
    await link(db, row, choice.primary, None, "USER", choice.match.reasons)
