"""Owner-scoped token storage, refresh, and disconnect."""

from datetime import UTC, datetime, timedelta, timezone
from uuid import UUID, uuid4

from sqlalchemy import delete, func, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import ConflictException, NotFoundException
from app.core.encryption.interface import EncryptionProvider, EncryptionUnavailable, stored_text
from app.core.security import hash_token
from app.modules.users.models import User
from app.modules.ingestion.gmail_batches import GmailImportBatch

from .models import ConnectedEmailAccount, EmailOAuthFlow
from .providers import EmailOAuthProvider, ProviderReauthRequired, ProviderTokens, ProviderUnavailable
from .schemas import ConnectionStatus, ConnectionSyncStatus


def now() -> datetime:
    """Return the UTC time for authorization deadlines."""
    return datetime.now(timezone.utc)


def expired(deadline: datetime | None, *, margin: int = 0) -> bool:
    """Compare an optional provider deadline with UTC."""
    if deadline is None:
        return False
    if deadline.tzinfo is None:
        deadline = deadline.replace(tzinfo=timezone.utc)
    return deadline <= now() + timedelta(seconds=margin)


async def lock_owner(db: AsyncSession, user_id: UUID) -> None:
    """Serialize connection and flow changes for an application account."""
    owner = await db.scalar(select(User.id).where(User.id == user_id).with_for_update())
    if owner is None:
        raise NotFoundException()


async def delete_flows(db: AsyncSession, user_id: UUID, provider: str) -> None:
    """Invalidate the owner's unfinished authorizations for the provider."""
    await db.execute(delete(EmailOAuthFlow).where(
        EmailOAuthFlow.user_id == user_id, EmailOAuthFlow.provider == provider,
    ))


class EmailConnections:
    """Manage email grants for the authenticated application account."""

    def __init__(self, provider: EmailOAuthProvider, encryption: EncryptionProvider) -> None:
        self.provider = provider
        self.encryption = encryption

    async def account(self, db: AsyncSession, user_id: UUID) -> ConnectedEmailAccount | None:
        """Look up a connection by authenticated owner and provider."""
        return await db.scalar(select(ConnectedEmailAccount).where(
            ConnectedEmailAccount.user_id == user_id,
            ConnectedEmailAccount.provider == self.provider.name,
        ).execution_options(populate_existing=True))

    async def status(self, db: AsyncSession, user_id: UUID) -> ConnectionStatus:
        """Return the owner's connection state without decrypting credentials."""
        return self._status(await self.account(db, user_id))

    def _status(self, account: ConnectedEmailAccount | None) -> ConnectionStatus:
        if account is None or account.status == "disconnected":
            return ConnectionStatus(status="disconnected")
        state = account.status
        if state == "connected" and expired(account.refresh_expires_at):
            state = "reauthorization_required"
        return ConnectionStatus.model_validate({"status": state, "scopes": self.provider.scopes})

    async def sync_status(self, db: AsyncSession, owner: UUID) -> ConnectionSyncStatus:
        """Read the current grant and its last clean import without touching Gmail."""
        account = await self.account(db, owner)
        last = None
        if account is not None and account.subject_digest and account.status in {"connected", "reauthorization_required"}:
            last = await db.scalar(select(func.max(GmailImportBatch.updated_at)).where(
                GmailImportBatch.owner_id == owner, GmailImportBatch.mailbox == account.subject_digest,
                GmailImportBatch.status == "completed",
            ))
        return ConnectionSyncStatus(
            **self._status(account).model_dump(),
            last_successful_sync_at=last.replace(tzinfo=last.tzinfo or UTC) if last is not None else None,
        )

    async def require_linkable(self, db: AsyncSession, user_id: UUID) -> None:
        """Require disconnect before replacing an active or pending-revocation grant."""
        status = await self.status(db, user_id)
        if status.status in {"connected", "revocation_pending"}:
            raise ConflictException("Disconnect the current Gmail account first.", "GMAIL_DISCONNECT_REQUIRED")

    async def save(
        self, db: AsyncSession, user_id: UUID, subject: str, tokens: ProviderTokens,
    ) -> None:
        """Save a new or reauthorized grant with globally unique provider identity."""
        digest = hash_token(subject)
        account = await self.account(db, user_id)
        if account and account.subject_digest not in {None, digest}:
            raise ConflictException("Disconnect the current Gmail account first.", "GMAIL_DISCONNECT_REQUIRED")
        other = await db.scalar(select(ConnectedEmailAccount.id).where(
            ConnectedEmailAccount.provider == self.provider.name,
            ConnectedEmailAccount.subject_digest == digest,
            ConnectedEmailAccount.user_id != user_id,
        ))
        if other is not None:
            raise _account_unavailable()
        try:
            async with db.begin_nested():
                if account is None:
                    account = ConnectedEmailAccount(id=uuid4(), user_id=user_id, provider=self.provider.name)
                await self._save_tokens(account, tokens)
                account.subject_digest = digest
                account.status = "connected"
                db.add(account)
                await db.flush()
        except IntegrityError:
            # Concurrent first links by different users are resolved by the uniqueness constraint.
            conflict = await db.scalar(select(ConnectedEmailAccount.id).where(
                ConnectedEmailAccount.provider == self.provider.name,
                ConnectedEmailAccount.subject_digest == digest,
            ))
            if conflict is not None:
                raise _account_unavailable() from None
            raise

    def _binding(self, account: ConnectedEmailAccount, purpose: str) -> str:
        return f"email:{self.provider.name}:{account.id}:{purpose}"

    async def _save_tokens(self, account: ConnectedEmailAccount, tokens: ProviderTokens) -> None:
        access = await self.encryption.encrypt(tokens.access, binding=self._binding(account, "access"))
        if tokens.refresh:
            refresh = await self.encryption.encrypt(tokens.refresh, binding=self._binding(account, "refresh"))
            account.refresh_ciphertext = refresh.encode("ascii")
            account.refresh_expires_at = (
                now() + timedelta(seconds=tokens.refresh_expires_in)
                if tokens.refresh_expires_in else None
            )
        elif tokens.refresh_expires_in:
            account.refresh_expires_at = now() + timedelta(seconds=tokens.refresh_expires_in)
        account.access_ciphertext = access.encode("ascii")
        account.access_expires_at = now() + timedelta(seconds=tokens.expires_in)

    async def authorized_access(self, account: ConnectedEmailAccount, *, force: bool = False) -> str:
        """Open or renew access under the caller's owner lock and transaction."""
        try:
            if not account.refresh_ciphertext or expired(account.refresh_expires_at):
                raise ProviderReauthRequired()
            if force or not account.access_ciphertext or expired(account.access_expires_at, margin=30):
                credential = await self.encryption.decrypt(
                    stored_text(account.refresh_ciphertext), binding=self._binding(account, "refresh"),
                )
                tokens = await self.provider.refresh(credential)
                await self._save_tokens(account, tokens)
                return tokens.access
            return await self.encryption.decrypt(
                stored_text(account.access_ciphertext), binding=self._binding(account, "access"),
            )
        except ProviderReauthRequired:
            self.invalidate_access(account)
            raise

    def invalidate_access(self, account: ConnectedEmailAccount) -> None:
        """Disable mailbox reads after a rejected grant; retain refresh only for revocation."""
        account.status = "reauthorization_required"
        account.access_ciphertext = None
        account.access_expires_at = None

    async def disconnect(self, db: AsyncSession, user_id: UUID) -> bool:
        """Disable local access immediately and try to revoke the Google grant."""
        await lock_owner(db, user_id)
        await delete_flows(db, user_id, self.provider.name)
        account = await self.account(db, user_id)
        if account is None or account.status == "disconnected":
            await db.commit()
            return True
        account.status = "revocation_pending"
        account.access_ciphertext = None
        account.access_expires_at = None
        await db.commit()

        await lock_owner(db, user_id)
        account = await self.account(db, user_id)
        if account is None or account.status != "revocation_pending":
            return True
        try:
            if account.refresh_ciphertext:
                credential = await self.encryption.decrypt(
                    stored_text(account.refresh_ciphertext), binding=self._binding(account, "refresh"),
                )
                await self.provider.revoke(credential)
        except (ProviderUnavailable, EncryptionUnavailable):
            return False
        account.refresh_ciphertext = None
        account.refresh_expires_at = None
        account.subject_digest = None
        account.status = "disconnected"
        await db.commit()
        return True


def _account_unavailable() -> ConflictException:
    return ConflictException("This Gmail account cannot be linked.", "GMAIL_ACCOUNT_UNAVAILABLE")
