"""Advance Gmail backfill checkpoints without posting to the ledger."""

from collections.abc import Awaitable, Callable
from datetime import UTC, timedelta
from hashlib import sha256
from uuid import UUID, uuid4

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import ConflictException, NotFoundException, ValidationException
from app.modules.email_connections.models import ConnectedEmailAccount
from app.modules.email_connections.providers import ProviderReauthRequired, ProviderUnavailable
from app.modules.email_connections.service import EmailConnections, lock_owner, now
from app.modules.transactions.reconciliation import stage_observation

from .contracts import SourceMetadata
from .gmail_api import GmailApi, GmailFailure, GmailUnauthorized, day_epoch, message_text
from .gmail_batches import GmailImportBatch, GmailImportRequest, GmailImportStatus
from .gmail_parser import parse_bank_alert
from .repository import CandidateRepository
from .service import gmail

_MAX_ATTEMPTS = 3
_TERMINAL = {"completed", "completed_with_errors", "failed"}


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
        batch = await db.get(GmailImportBatch, (owner, batch_id))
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
        batch = await db.get(GmailImportBatch, (owner, request.batch_id))
        if batch is not None:
            self._check_range(batch, request)
            if batch.status in _TERMINAL or (
                batch.retry_at is not None and batch.retry_at.replace(tzinfo=UTC) > now()
            ):
                return GmailImportStatus.model_validate(batch)
        account = await self.connections.account(db, owner)
        if account is None or not account.subject_digest or account.status != "connected":
            if batch is None:
                raise ProviderReauthRequired()
            self._pause_for_grant(batch)
        else:
            batch = batch or self._start(db, owner, account.subject_digest, request)
            if batch.mailbox != account.subject_digest:
                raise ConflictException("Reconnect the mailbox that started this batch.", "GMAIL_BATCH_MAILBOX_CHANGED")
            await self._process(db, batch, _Mailbox(self.connections, account))
        await db.flush()
        return GmailImportStatus.model_validate(batch)

    @staticmethod
    def _start(db: AsyncSession, owner: UUID, mailbox: str, request: GmailImportRequest) -> GmailImportBatch:
        tomorrow = now().date() + timedelta(days=1)
        start, end = request.date_from or tomorrow - timedelta(days=7), request.date_to or tomorrow
        if end > tomorrow:
            raise ValidationException("The Gmail import date range cannot end after tomorrow UTC.")
        batch = GmailImportBatch(
            owner_id=owner, batch_id=request.batch_id, mailbox=mailbox, date_from=start, date_to=end,
            status="running", pending_ids=[], at_last_page=False, attempts=0,
            staged=0, duplicates=0, skipped=0, failed=0,
        )
        db.add(batch)
        return batch

    @staticmethod
    def _check_range(batch: GmailImportBatch, request: GmailImportRequest) -> None:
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
            while batch.pending_ids and batch.status == "running":
                if not await self._consume(batch, mailbox, repository, batch.pending_ids[0]):
                    return
                batch.pending_ids = batch.pending_ids[1:]
                batch.attempts = 0
            if batch.status == "running" and batch.at_last_page:
                batch.status = "completed_with_errors" if batch.failed else "completed"
        except ProviderReauthRequired:
            self._pause_for_grant(batch)
        except ProviderUnavailable:
            if not _retry(batch, GmailFailure(retryable=True)):
                batch.status, batch.error_code = "failed", "GMAIL_PROVIDER_UNAVAILABLE"

    async def _next_page(self, batch: GmailImportBatch, mailbox: _Mailbox) -> None:
        try:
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
        batch.attempts = 0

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
            if _retry(batch, error):
                return False
            batch.failed += 1
        return True

    async def _stage_message(
        self, batch: GmailImportBatch, mailbox: _Mailbox, repository: CandidateRepository, metadata: SourceMetadata,
    ) -> None:
        message = await mailbox.call(lambda token: self.api.message(token, metadata.delivery_id))
        if not day_epoch(batch.date_from) * 1000 <= message.internalDate < day_epoch(batch.date_to) * 1000:
            batch.skipped += 1
            return
        result = parse_bank_alert(message_text(message))
        if result.facts is not None:
            await stage_observation(
                repository.db, batch.owner_id, gmail, (result.facts, result.confidence), metadata, repository,
            )
            batch.staged += 1
        elif result.outcome == "failed":
            batch.failed += 1
        else:
            batch.skipped += 1
