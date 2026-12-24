"""Single-use OAuth state, PKCE, and app-session-bound completion."""

import base64
import hashlib
import hmac
import secrets
from datetime import timedelta
from urllib.parse import urlencode
from uuid import UUID

from sqlalchemy import delete, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import Settings
from app.core.encryption.interface import EncryptionUnavailable, stored_text
from app.core.exceptions import AppException, NotFoundException, UnauthorizedException
from app.core.security import hash_token
from app.modules.auth.sessions import require_active_session

from .models import EmailOAuthFlow
from .schemas import AuthorizationResponse, ConnectionStatus, Platform
from .service import EmailConnections, delete_flows, lock_owner, now


def _base64(value: bytes) -> str:
    return base64.urlsafe_b64encode(value).rstrip(b"=").decode("ascii")


class EmailAuthorization:
    """Bind provider consent to the app session and the browser return."""

    def __init__(self, settings: Settings, connections: EmailConnections) -> None:
        self.connections = connections
        self.provider = connections.provider
        self.encryption = connections.encryption
        self.return_urls = {
            "android": settings.GMAIL_ANDROID_RETURN_URL, "angular": settings.GMAIL_ANGULAR_RETURN_URL,
        }
        self.pkce_key = hmac.digest(settings.SECRET_KEY.encode(), b"email-oauth:pkce:v1", "sha256")

    def _verifier(self, flow_id: UUID) -> str:
        return _base64(hmac.digest(self.pkce_key, flow_id.bytes, "sha256"))

    def _binding(self, flow_id: UUID) -> str:
        return f"email:{self.provider.name}:{flow_id}:code"

    async def begin(
        self, db: AsyncSession, user_id: UUID, session_id: UUID | None, platform: Platform,
    ) -> AuthorizationResponse:
        """Start a ten-minute authorization attempt for the current app session."""
        if session_id is None:
            raise UnauthorizedException("A current app session is required.", code="SESSION_REQUIRED")
        stale = (
            select(EmailOAuthFlow.id).where(EmailOAuthFlow.expires_at <= now())
            .order_by(EmailOAuthFlow.expires_at, EmailOAuthFlow.id).limit(100)
            .with_for_update(skip_locked=True)
        )
        await db.execute(delete(EmailOAuthFlow).where(EmailOAuthFlow.id.in_(stale)))
        await db.commit()
        await lock_owner(db, user_id)
        await self.connections.require_linkable(db, user_id)
        await delete_flows(db, user_id, self.provider.name)
        state = secrets.token_urlsafe(32)
        flow = EmailOAuthFlow(
            user_id=user_id, session_id=session_id, provider=self.provider.name,
            platform=platform, state_digest=hash_token(state), expires_at=now() + timedelta(minutes=10),
        )
        db.add(flow)
        await db.flush()
        challenge = _base64(hashlib.sha256(self._verifier(flow.id).encode()).digest())
        await db.commit()
        return AuthorizationResponse(
            flow_id=flow.id, expires_at=flow.expires_at,
            authorization_url=self.provider.authorization_url(state, challenge),
        )

    async def callback(
        self, db: AsyncSession, state: str, code: str | None, error: str | None,
    ) -> str:
        """Consume valid state and issue a browser-only, opaque completion result."""
        if len(state) != 43:
            raise _invalid_state()
        flow = await db.scalar(select(EmailOAuthFlow).where(
            EmailOAuthFlow.provider == self.provider.name,
            EmailOAuthFlow.state_digest == hash_token(state),
            EmailOAuthFlow.expires_at > now(),
        ).with_for_update())
        if flow is None:
            raise _invalid_state()
        try:
            await require_active_session(db, flow.user_id, flow.session_id)
        except UnauthorizedException:
            raise _invalid_state() from None
        flow.state_digest = None
        params = {"flow_id": str(flow.id)}
        if error or not code or len(code.encode()) > 3072:
            params["status"] = "denied" if error == "access_denied" else "provider_error"
            await db.delete(flow)
        else:
            result = secrets.token_urlsafe(32)
            encrypted = await self.encryption.encrypt(code, binding=self._binding(flow.id))
            flow.code_ciphertext = encrypted.encode("ascii")
            flow.result_digest = hash_token(result)
            params.update(status="authorized", result=result)
        await db.commit()
        return self.return_urls[flow.platform] + "#" + urlencode(params)

    async def complete(
        self, db: AsyncSession, user_id: UUID, session_id: UUID | None, flow_id: UUID, result: str,
    ) -> ConnectionStatus:
        """Complete only when the same app session presents the browser's proof."""
        await lock_owner(db, user_id)
        flow = await db.scalar(select(EmailOAuthFlow).where(
            EmailOAuthFlow.id == flow_id, EmailOAuthFlow.user_id == user_id,
            EmailOAuthFlow.session_id == session_id, EmailOAuthFlow.provider == self.provider.name,
            EmailOAuthFlow.result_digest == hash_token(result), EmailOAuthFlow.expires_at > now(),
        ).with_for_update())
        if flow is None or flow.code_ciphertext is None:
            raise NotFoundException()
        await db.delete(flow)
        try:
            await self.connections.require_linkable(db, user_id)
            code = await self.encryption.decrypt(
                stored_text(flow.code_ciphertext), binding=self._binding(flow.id),
            )
            subject, tokens = await self.provider.exchange(code, self._verifier(flow.id))
            await self.connections.save(db, user_id, subject, tokens)
        except EncryptionUnavailable:
            await db.rollback()
            raise
        except AppException:
            await db.commit()
            raise
        await db.commit()
        return await self.connections.status(db, user_id)


def _invalid_state() -> AppException:
    return AppException("Invalid or expired OAuth state.", "INVALID_OAUTH_STATE", 400)
