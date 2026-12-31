"""Advance Gmail backfill checkpoints without posting to the ledger."""

from collections.abc import Awaitable, Callable
from datetime import UTC, timedelta
from hashlib import sha256
from uuid import UUID, uuid4

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import ConflictException, NotFoundException, ValidationException
from app.core.encryption.interface import EncryptionUnavailable
from app.modules.accounts.models import Account
from app.modules.accounts.schemas import AccountCreate, AccountType
from app.modules.accounts.service import AccountService
from app.modules.email_connections.models import ConnectedEmailAccount
from app.modules.email_connections.providers import ProviderReauthRequired, ProviderUnavailable
from app.modules.email_connections.service import EmailConnections, lock_owner, now
from app.modules.finance_periods import IST
from app.modules.transactions.reconciliation import stage_observation

from .contracts import ObservationFacts, SourceMetadata
from .gmail_api import PAGE_SIZE, GmailApi, GmailFailure, GmailUnauthorized, day_epoch, message_text
from .gmail_batches import (
    GmailHistoryCheckpoint, GmailImportBatch, GmailImportRequest, GmailImportStatus, GmailSyncAlias,
)
from .gmail_parser import AlertResult, parse_bank_alert
from .repository import CandidateRepository
from .service import gmail

_MAX_ATTEMPTS = 3
_TERMINAL = {"completed", "completed_with_errors", "failed"}


async def _find_batch(db: AsyncSession, owner: UUID, key: UUID) -> GmailImportBatch | None:
    alias = await db.get(GmailSyncAlias, (owner, key))
    return await db.get(GmailImportBatch, (owner, alias.target_id if alias else key))


def _not_due(batch: GmailImportBatch) -> bool:
    return batch.status in _TERMINAL or (
        batch.retry_at is not None and batch.retry_at.replace(tzinfo=UTC) > now()
    )


class _Mailbox:
    def __init__(self, connections: EmailConnections, account: ConnectedEmailAccount) -> None:
        self.connections = connections
        self.account = account
        self.token: str | None = None
        self.renewed = False

    async def call[Result](self, read: Callable[[str], Awaitable[Result]]) -> Result:
        if self.token is None:
            self.token = await self.connections.authorized_access(self.account)
        try:
            return await read(self.token)
        except GmailUnauthorized:
            if not self.renewed:
                self.token = await self.connections.authorized_access(self.account, force=True)
                self.renewed = True
                try:
                    return await read(self.token)
                except GmailUnauthorized:
                    self.connections.invalidate_access(self.account)
                    raise ProviderReauthRequired() from None
        self.connections.invalidate_access(self.account)
        raise ProviderReauthRequired()


def _retry(batch: GmailImportBatch, error: GmailFailure) -> bool:
    """Retain a transient failure's checkpoint and honor the provider retry hint."""
    batch.attempts += 1
    if not error.retryable or batch.attempts >= _MAX_ATTEMPTS:
        return False
    delay = max(error.retry_after, 2 ** batch.attempts)
    batch.retry_at = now() + timedelta(seconds=delay)
    batch.status = "retry_wait"
    batch.error_code = "GMAIL_TEMPORARY_FAILURE"
    return True


class GmailImports:
    """Run a bounded synchronous slice; all progress lives in PostgreSQL."""

    def __init__(self, connections: EmailConnections, api: GmailApi) -> None:
        self.connections = connections
        self.api = api

    @staticmethod
    async def status(db: AsyncSession, owner: UUID, batch_id: UUID) -> GmailImportStatus:
        """Read the request owner's own batch, independent of the connection state."""
        batch = await _find_batch(db, owner, batch_id)
        if batch is None:
            raise NotFoundException("Gmail batch not found.", "GMAIL_BATCH_NOT_FOUND")
        return GmailImportStatus.model_validate(batch)

    @staticmethod
    async def recent(db: AsyncSession, owner: UUID) -> list[GmailImportStatus]:
        """List recent owner-private batches without retrieving provider credentials."""
        query = select(GmailImportBatch).where(GmailImportBatch.owner_id == owner).order_by(
            GmailImportBatch.created_at.desc(), GmailImportBatch.batch_id.desc(),
        ).limit(10)
        return [GmailImportStatus.model_validate(row) for row in await db.scalars(query)]

    async def advance(
        self, db: AsyncSession, owner: UUID, request: GmailImportRequest | None,
    ) -> GmailImportStatus:
        """Serialize checkpoint and grant changes, then commit the slice with its candidates."""
        await lock_owner(db, owner)
        request = request or GmailImportRequest(batch_id=uuid4())
        batch = await _find_batch(db, owner, request.batch_id)
        if batch is not None:
            self._check_range(batch, request)
            if _not_due(batch):
                return GmailImportStatus.model_validate(batch)
        account = await self.connections.account(db, owner)
        if account is None or not account.subject_digest or account.status != "connected":
            if batch is None:
                raise ProviderReauthRequired()
            self._pause_for_grant(batch)
        else:
            batch = batch or await self._start(db, owner, account.subject_digest, request)
            if batch.mailbox != account.subject_digest:
                raise ConflictException("Reconnect the mailbox that started this batch.", "GMAIL_BATCH_MAILBOX_CHANGED")
            if not _not_due(batch):
                await self._process(db, batch, _Mailbox(self.connections, account))
        await db.flush()
        return GmailImportStatus.model_validate(batch)

    @staticmethod
    async def _start(
        db: AsyncSession, owner: UUID, mailbox: str, request: GmailImportRequest,
    ) -> GmailImportBatch:
        mode = request.mode or "historical"
        checkpoint = None
        if mode == "incremental":
            active = await db.scalar(select(GmailImportBatch).where(
                GmailImportBatch.owner_id == owner, GmailImportBatch.mailbox == mailbox,
                GmailImportBatch.mode == mode, GmailImportBatch.status.not_in(_TERMINAL),
            ).order_by(GmailImportBatch.created_at).limit(1))
            if active is not None:
                db.add(GmailSyncAlias(owner_id=owner, request_id=request.batch_id, target_id=active.batch_id))
                return active
            checkpoint = await db.get(GmailHistoryCheckpoint, (owner, mailbox))
        tomorrow = now().astimezone(IST).date() + timedelta(days=1)
        start, end = request.date_from or tomorrow - timedelta(days=7), request.date_to or tomorrow
        if end > tomorrow:
            raise ValidationException("The Gmail import date range cannot end after tomorrow.")
        batch = GmailImportBatch(
            owner_id=owner, batch_id=request.batch_id, mailbox=mailbox, date_from=start, date_to=end,
            status="running", pending_ids=[], at_last_page=False, attempts=0,
            staged=0, duplicates=0, skipped=0, failed=0,
            mode=mode, stage="history" if checkpoint else "bootstrap" if mode == "incremental" else "historical",
            history_start=checkpoint.history_id if checkpoint else None, pages_processed=0, coverage_gap=False,
        )
        db.add(batch)
        return batch

    @staticmethod
    def _check_range(batch: GmailImportBatch, request: GmailImportRequest) -> None:
        if request.mode is not None and request.mode != batch.mode:
            raise ConflictException("The original Gmail batch mode is immutable.", "GMAIL_BATCH_MODE_CONFLICT")
        if batch.mode == "incremental" and request.date_from is not None:
            raise ValidationException("Incremental synchronization does not take dates.")
        if request.date_from is not None and (batch.date_from, batch.date_to) != (request.date_from, request.date_to):
            raise ConflictException("The original Gmail batch range is immutable.", "GMAIL_BATCH_RANGE_CONFLICT")

    @staticmethod
    def _pause_for_grant(batch: GmailImportBatch) -> None:
        batch.status = "reauthorization_required"
        batch.error_code = "PROVIDER_REAUTH_REQUIRED"
        batch.retry_at = None

    async def _process(self, db: AsyncSession, batch: GmailImportBatch, mailbox: _Mailbox) -> None:
        batch.status, batch.error_code, batch.retry_at = "running", None, None
        try:
            if not batch.pending_ids and not batch.at_last_page:
                await self._next_page(batch, mailbox)
            repository = CandidateRepository(db)
            for message_id in batch.pending_ids[:PAGE_SIZE] if batch.status == "running" else []:
                if not await self._consume(batch, mailbox, repository, message_id):
                    return
                batch.pending_ids = batch.pending_ids[1:]
                batch.attempts = 0
            if batch.status == "running" and batch.at_last_page and not batch.pending_ids:
                await self._finish(db, batch)
        except ProviderReauthRequired:
            self._pause_for_grant(batch)
        except (ProviderUnavailable, EncryptionUnavailable):
            if not _retry(batch, GmailFailure(retryable=True)):
                batch.status, batch.error_code = "failed", "GMAIL_PROVIDER_UNAVAILABLE"

    async def _next_page(self, batch: GmailImportBatch, mailbox: _Mailbox) -> None:
        try:
            if batch.stage == "history":
                await self._history_page(batch, mailbox)
                return
            if batch.mode == "incremental" and batch.history_start is None:
                profile = await mailbox.call(self.api.watermark)
                batch.history_start = profile.historyId
            page = await mailbox.call(
                lambda token: self.api.list_page(token, batch.date_from, batch.date_to, batch.cursor)
            )
            if page.nextPageToken is not None and page.nextPageToken == batch.cursor:
                raise GmailFailure()
        except GmailFailure as error:
            if not _retry(batch, error):
                batch.status, batch.error_code = "failed", "GMAIL_PAGE_UNAVAILABLE"
            return
        batch.cursor = page.nextPageToken
        batch.pending_ids = [item.id for item in page.messages]
        batch.at_last_page = page.nextPageToken is None
        batch.pages_processed += 1
        batch.attempts = 0

    async def _history_page(self, batch: GmailImportBatch, mailbox: _Mailbox) -> None:
        start = batch.history_start
        if start is None:
            raise GmailFailure()
        try:
            page = await mailbox.call(lambda token: self.api.history(token, start, batch.cursor))
        except GmailFailure as error:
            if error.status != 404 or batch.coverage_gap:
                raise
            tomorrow = now().astimezone(IST).date() + timedelta(days=1)
            batch.date_from, batch.date_to = tomorrow - timedelta(days=7), tomorrow
            batch.stage, batch.coverage_gap = "recovery", True
            batch.cursor = batch.history_start = batch.history_target = None
            batch.attempts = 0
            return
        if (page.nextPageToken is not None and page.nextPageToken == batch.cursor) or int(page.historyId) < int(start):
            raise GmailFailure()
        batch.cursor = page.nextPageToken
        batch.pending_ids = list(dict.fromkeys(
            added.message.id for record in page.history for added in record.messagesAdded
        ))
        batch.at_last_page = page.nextPageToken is None
        batch.history_target = page.historyId if batch.at_last_page else None
        batch.pages_processed += 1
        batch.attempts = 0

    @staticmethod
    async def _finish(db: AsyncSession, batch: GmailImportBatch) -> None:
        if batch.stage in {"bootstrap", "recovery"}:
            batch.stage, batch.at_last_page = "history", False
            return
        if batch.stage == "history":
            target = batch.history_target
            if target is None:
                raise GmailFailure()
            checkpoint = await db.get(GmailHistoryCheckpoint, (batch.owner_id, batch.mailbox))
            if checkpoint is None:
                db.add(GmailHistoryCheckpoint(owner_id=batch.owner_id, mailbox=batch.mailbox, history_id=target))
            else:
                checkpoint.history_id = target
        batch.status = "completed_with_errors" if batch.failed else "completed"

    async def _consume(
        self, batch: GmailImportBatch, mailbox: _Mailbox, repository: CandidateRepository, message_id: str,
    ) -> bool:
        namespace = sha256(f"{batch.owner_id}:{batch.mailbox}".encode()).hexdigest()
        metadata = SourceMetadata(namespace=f"gmail:{namespace}", delivery_id=message_id, import_batch_id=batch.batch_id)
        if await repository.contains(batch.owner_id, gmail.source, metadata):
            batch.duplicates += 1
            return True
        try:
            await self._stage_message(batch, mailbox, repository, metadata)
        except GmailFailure as error:
            if error.status == 404:
                batch.skipped += 1  # The message was deleted before it could be read.
                return True
            if _retry(batch, error):
                return False
            batch.failed += 1
            if batch.mode == "incremental":
                batch.status, batch.error_code = "failed", "GMAIL_MESSAGE_UNAVAILABLE"
                return False
        return True

    async def _stage_message(
        self, batch: GmailImportBatch, mailbox: _Mailbox, repository: CandidateRepository, metadata: SourceMetadata,
    ) -> None:
        message = await mailbox.call(lambda token: self.api.message(token, metadata.delivery_id))
        if batch.stage != "history" and not (
            day_epoch(batch.date_from) * 1000 <= message.internalDate < day_epoch(batch.date_to) * 1000
        ):
            batch.skipped += 1
            return
        result = parse_bank_alert(message_text(message))
        if result.facts is not None:
            await self._ensure_account(repository.db, batch.owner_id, result, result.facts)
            await stage_observation(
                repository.db, batch.owner_id, gmail, (result.facts, result.confidence), metadata, repository,
            )
            batch.staged += 1
        elif result.outcome == "failed":
            batch.failed += 1
        else:
            batch.skipped += 1

    @staticmethod
    async def _ensure_account(
        db: AsyncSession, owner: UUID, result: AlertResult, facts: ObservationFacts,
    ) -> None:
        """Create a unique zero-balance account once for each discovered 4-digit suffix and currency."""
        suffix = facts.account_reference
        if not suffix or len(suffix) != 4 or not suffix.isascii() or not suffix.isdigit():
            return
        existing = await db.scalar(select(Account.id).where(
            Account.user_id == owner,
            Account.currency == facts.currency,
            Account.account_number_suffix == suffix,
        ).limit(1))
        if existing is not None:
            return
        name = result.account_label or (f"Credit Card ••{suffix}" if result.is_credit_card else f"Account ••{suffix}")
        account_type = AccountType.CREDIT_CARD if result.is_credit_card else AccountType.BANK
        await AccountService().create(
            db, owner,
            AccountCreate(
                name=name, account_type=account_type, currency=facts.currency,
                opening_balance="0.00", account_number_suffix=suffix,
            ),
        )
