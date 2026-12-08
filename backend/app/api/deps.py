"""Shared API dependencies: authentication guards and database sessions."""

import uuid
from dataclasses import dataclass
from typing import TYPE_CHECKING

from fastapi import Depends
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import ForbiddenException, UnauthorizedException
from app.core.security import decode_access_token
from app.db.session import get_db

if TYPE_CHECKING:
    from app.modules.users.models import User

bearer_scheme = HTTPBearer(
    scheme_name="BearerAuth", bearerFormat="JWT", auto_error=False,
)


@dataclass(frozen=True)
class AuthenticatedUser:
    """Authenticated identity and the access token's login session, if present."""

    user: "User"
    session_id: uuid.UUID | None


async def get_authenticated_user(
    credentials: HTTPAuthorizationCredentials | None = Depends(bearer_scheme),
    db: AsyncSession = Depends(get_db),
) -> AuthenticatedUser:
    """Validate the access JWT, its account, and its session."""
    if credentials is None:
        raise UnauthorizedException(
            detail="Authentication credentials were not provided.",
            code="NOT_AUTHENTICATED",
        )

    payload = decode_access_token(credentials.credentials)
    user_id_str = payload.get("sub")
    if not isinstance(user_id_str, str) or not user_id_str:
        raise UnauthorizedException(
            detail="Invalid token payload: missing user identifier.",
            code="INVALID_TOKEN_SUBJECT",
        )

    try:
        user_uuid = uuid.UUID(user_id_str)
    except ValueError as exc:
        raise UnauthorizedException(
            detail="Invalid token subject format.",
            code="INVALID_TOKEN_FORMAT",
        ) from exc

    # Avoid top-level circular import with user module
    from app.modules.users.service import UserService

    user_service = UserService()
    user = await user_service.get_by_id(db, user_uuid)
    if not user:
        raise UnauthorizedException(
            detail="User account no longer exists.",
            code="USER_NOT_FOUND",
        )

    if not user.is_active:
        raise ForbiddenException(
            detail="User account has been deactivated.",
            code="USER_INACTIVE",
        )

    session_id = None
    if "sid" in payload:
        from app.modules.auth.sessions import require_active_session

        try:
            session_id = uuid.UUID(payload["sid"])
        except (AttributeError, TypeError, ValueError):
            raise UnauthorizedException("Invalid token session.", code="INVALID_TOKEN") from None
        await require_active_session(db, user.id, session_id)

    return AuthenticatedUser(user=user, session_id=session_id)


async def get_current_user(
    authenticated: AuthenticatedUser = Depends(get_authenticated_user),
) -> "User":
    """Return the active User from a validated access token."""
    return authenticated.user


async def get_current_active_user(
    current_user: "User" = Depends(get_current_user),
) -> "User":
    """Ensure current user is active."""
    return current_user
