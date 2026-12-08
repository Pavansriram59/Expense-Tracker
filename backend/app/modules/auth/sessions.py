"""Session issuance, rotation, revocation, and bearer authorization."""

from datetime import datetime, timedelta, timezone
from uuid import UUID

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.authorization import require_owner
from app.core.config import get_settings
from app.core.exceptions import NotFoundException, UnauthorizedException
from app.core.security import create_access_token, create_refresh_token, hash_token, validate_refresh_token
from app.modules.auth.models import AuthSession, RefreshToken
from app.modules.auth.schemas import TokenResponse
from app.modules.users.models import User

settings = get_settings()


async def require_active_session(db: AsyncSession, user_id: UUID, session_id: UUID) -> None:
    """Require a live session owned by the JWT subject."""
    active = await db.scalar(
        select(AuthSession.id).where(
            AuthSession.id == session_id,
            AuthSession.user_id == user_id,
            AuthSession.expires_at > datetime.now(timezone.utc),
            AuthSession.revocation_reason.is_(None),
        )
    )
    if active is None:
        raise UnauthorizedException("Session is no longer active.", code="SESSION_INACTIVE")


def _issue_pair(db: AsyncSession, session: AuthSession) -> TokenResponse:
    expires_at = session.expires_at
    if expires_at.tzinfo is None:
        expires_at = expires_at.replace(tzinfo=timezone.utc)
    refresh = create_refresh_token(session.user_id, session.id, expires_at)
    db.add(
        RefreshToken(
            user_id=session.user_id, family_id=session.id,
            token_hash=hash_token(refresh), expires_at=expires_at,
        )
    )
    return TokenResponse(
        access_token=create_access_token(str(session.user_id), session.id),
        refresh_token=refresh,
        expires_in=settings.ACCESS_TOKEN_EXPIRE_MINUTES * 60,
    )


async def start_session(db: AsyncSession, user_id: UUID) -> TokenResponse:
    """Create independent refresh and access credentials for a login."""
    session = AuthSession(
        user_id=user_id,
        expires_at=datetime.now(timezone.utc) + timedelta(days=settings.REFRESH_TOKEN_EXPIRE_DAYS),
    )
    db.add(session)
    await db.flush()
    tokens = _issue_pair(db, session)
    await db.commit()
    return tokens


async def _lock_session(db: AsyncSession, user_id: UUID, session_id: UUID) -> AuthSession | None:
    # Lock the family before reading its mutable token state. Logout takes the same lock.
    return await db.scalar(
        select(AuthSession)
        .where(AuthSession.id == session_id, AuthSession.user_id == user_id)
        .with_for_update()
    )


async def _lookup_token_family(db: AsyncSession, digest: str) -> tuple[UUID, UUID] | None:
    result = await db.execute(
        select(RefreshToken.user_id, RefreshToken.family_id).where(RefreshToken.token_hash == digest)
    )
    row = result.one_or_none()
    return (row.user_id, row.family_id) if row is not None else None


def _expired(deadline: datetime) -> bool:
    if deadline.tzinfo is None:
        deadline = deadline.replace(tzinfo=timezone.utc)
    return deadline <= datetime.now(timezone.utc)


async def _require_usable_token(
    db: AsyncSession, session: AuthSession, token: RefreshToken,
) -> None:
    if session.revocation_reason == "reuse":
        raise UnauthorizedException("Refresh token reuse detected.", code="TOKEN_REUSE_DETECTED")
    if session.revocation_reason is not None:
        raise UnauthorizedException("Refresh token was revoked.", code="REFRESH_TOKEN_REVOKED")
    if _expired(session.expires_at) or _expired(token.expires_at):
        raise UnauthorizedException("Refresh token has expired.", code="REFRESH_TOKEN_EXPIRED")
    if token.revoked:
        session.revocation_reason = "reuse"
        await db.commit()
        raise UnauthorizedException("Refresh token reuse detected.", code="TOKEN_REUSE_DETECTED")
    user = await db.get(User, session.user_id)
    if user is None or not user.is_active:
        session.revocation_reason = "inactive"
        await db.commit()
        raise UnauthorizedException("User account is inactive.", code="USER_INACTIVE")


async def rotate_refresh_token(db: AsyncSession, raw_token: str) -> TokenResponse:
    """Consume a refresh token exactly once and revoke its session on replay."""
    claims = validate_refresh_token(raw_token)
    digest = hash_token(raw_token)
    family = claims if claims is not None else await _lookup_token_family(db, digest)
    if family is None:
        raise UnauthorizedException("Invalid refresh token.", code="INVALID_REFRESH_TOKEN")
    session = await _lock_session(db, *family)
    token = await db.scalar(
        select(RefreshToken).where(
            RefreshToken.token_hash == digest,
            RefreshToken.user_id == family[0],
            RefreshToken.family_id == family[1],
        )
    )
    if session is None or token is None:
        raise UnauthorizedException("Invalid refresh token.", code="INVALID_REFRESH_TOKEN")
    await _require_usable_token(db, session, token)
    token.revoked = True
    tokens = _issue_pair(db, session)
    await db.commit()
    return tokens


async def revoke_session(
    db: AsyncSession, user_id: UUID, session_id: UUID | None, refresh_token: str | None,
) -> None:
    """Revoke the caller's session, optionally checking the supplied refresh token."""
    if refresh_token is not None:
        family = await _lookup_token_family(db, hash_token(refresh_token))
        if family is None:
            raise NotFoundException()
        require_owner(user_id, family[0])
        if session_id is not None and family[1] != session_id:
            raise NotFoundException()
        session_id = family[1]
    if session_id is None:
        raise UnauthorizedException("Session credentials are required.", code="SESSION_REQUIRED")
    session = await _lock_session(db, user_id, session_id)
    if session is None:
        raise NotFoundException()
    if session.revocation_reason is None:
        session.revocation_reason = "logout"
    await db.commit()
