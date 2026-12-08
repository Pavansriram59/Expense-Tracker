"""Security utilities: password hashing, JWT operations, and token hashing."""

import hashlib
import hmac
import re
import secrets
from datetime import datetime, timedelta, timezone
from typing import Any
from uuid import UUID

import bcrypt
import jwt
from anyio import CapacityLimiter, to_thread
from argon2 import PasswordHasher, profiles
from argon2.exceptions import InvalidHashError, VerificationError

from app.core.config import get_settings
from app.core.exceptions import UnauthorizedException

settings = get_settings()

ALGORITHM = "HS256"
_REFRESH_TYPE = "finance-refresh+jwt"
_REFRESH_AUDIENCE = "finance-tracker:refresh"
_REFRESH_KEY = hmac.digest(settings.SECRET_KEY.encode(), b"finance-tracker:refresh:v1", "sha256")
_LEGACY_REFRESH = re.compile(r"[A-Za-z0-9_-]{64}")
_LEGACY_BCRYPT_PREFIXES = ("$2a$", "$2b$", "$2y$")
_BCRYPT_MAX_BYTES = 72
_PASSWORD_HASHER = PasswordHasher.from_parameters(profiles.RFC_9106_LOW_MEMORY)
# Each Argon2 operation uses 64 MiB. Bound concurrent work per process.
_PASSWORD_WORKERS = CapacityLimiter(4)
_DUMMY_HASH = _PASSWORD_HASHER.hash(secrets.token_urlsafe(32))


async def hash_password(password: str) -> str:
    """Create a salted Argon2id hash without blocking the event loop."""
    return await to_thread.run_sync(_PASSWORD_HASHER.hash, password, limiter=_PASSWORD_WORKERS)


def _verify_password(password: str, stored_hash: str) -> bool:
    try:
        if stored_hash.startswith(_LEGACY_BCRYPT_PREFIXES):
            return bcrypt.checkpw(
                password.encode("utf-8")[:_BCRYPT_MAX_BYTES], stored_hash.encode("ascii")
            )
        if stored_hash.startswith("$argon2id$"):
            return _PASSWORD_HASHER.verify(stored_hash, password)
    except (InvalidHashError, VerificationError, ValueError):
        return False
    return False


async def verify_password(password: str, stored_hash: str | None) -> bool:
    """Verify a stored hash and perform comparable work for unknown accounts."""
    matches = await to_thread.run_sync(
        _verify_password, password, stored_hash or _DUMMY_HASH, limiter=_PASSWORD_WORKERS,
    )
    return bool(stored_hash) and matches


def password_needs_rehash(password: str, stored_hash: str) -> bool:
    """Identify hashes that can be upgraded after successful credential verification."""
    if stored_hash.startswith(_LEGACY_BCRYPT_PREFIXES):
        # At the bcrypt limit, the verified bytes could be a prefix of the original password.
        return len(password.encode("utf-8")) < _BCRYPT_MAX_BYTES
    return _PASSWORD_HASHER.check_needs_rehash(stored_hash)


# =============================================================================
# JWT Access Tokens
# =============================================================================

def create_access_token(subject: str, session_id: UUID) -> str:
    """Generate a signed JWT access token for a user."""
    now = datetime.now(timezone.utc)
    expire = now + timedelta(minutes=settings.ACCESS_TOKEN_EXPIRE_MINUTES)

    payload = {
        "sub": subject,
        "sid": str(session_id),
        "type": "access",
        "iat": int(now.timestamp()),
        "nbf": int(now.timestamp()),
        "exp": int(expire.timestamp()),
        "jti": secrets.token_hex(16),
    }

    return jwt.encode(payload, settings.SECRET_KEY, algorithm=ALGORITHM)


def decode_access_token(token: str) -> dict[str, Any]:
    """Decode and validate a JWT access token.

    Raises UnauthorizedException if token is expired, invalid, or wrong type.
    """
    try:
        payload = jwt.decode(
            token,
            settings.SECRET_KEY,
            algorithms=[ALGORITHM],
            options={"require": ["exp", "iat", "nbf", "sub", "type"]},
        )
        if payload.get("type") != "access":
            raise UnauthorizedException("Invalid token type", code="INVALID_TOKEN_TYPE")
        return payload
    except jwt.ExpiredSignatureError as exc:
        raise UnauthorizedException("Access token has expired", code="TOKEN_EXPIRED") from exc
    except (jwt.InvalidTokenError, TypeError, OverflowError) as exc:
        raise UnauthorizedException("Invalid access token", code="INVALID_TOKEN") from exc


# =============================================================================
# Refresh tokens
# =============================================================================

def hash_token(raw_token: str) -> str:
    """Compute SHA-256 hex digest of a token string for safe storage and lookup."""
    return hashlib.sha256(raw_token.encode("utf-8")).hexdigest()


def create_refresh_token(user_id: UUID, session_id: UUID, expires_at: datetime) -> str:
    """Sign a refresh-only JWT bound to the user, session, and original deadline."""
    now = datetime.now(timezone.utc)
    return jwt.encode(
        {
            "sub": str(user_id),
            "sid": str(session_id),
            "type": "refresh",
            "aud": _REFRESH_AUDIENCE,
            "jti": secrets.token_hex(32),
            "iat": int(now.timestamp()),
            "nbf": int(now.timestamp()),
            "exp": int(expires_at.timestamp()),
        },
        _REFRESH_KEY,
        algorithm=ALGORITHM,
        headers={"typ": _REFRESH_TYPE},
    )


def validate_refresh_token(token: str) -> tuple[UUID, UUID] | None:
    """Verify a refresh JWT and return its user and session, or accept legacy syntax."""
    if _LEGACY_REFRESH.fullmatch(token):
        return None
    try:
        decoded = jwt.decode_complete(
            token, _REFRESH_KEY, algorithms=[ALGORITHM], audience=_REFRESH_AUDIENCE,
            options={"require": ["sub", "sid", "type", "aud", "jti", "iat", "nbf", "exp"]},
        )
        claims = decoded["payload"]
        if decoded["header"].get("typ") != _REFRESH_TYPE or claims["type"] != "refresh":
            raise jwt.InvalidTokenError()
        return UUID(claims["sub"]), UUID(claims["sid"])
    except jwt.ExpiredSignatureError:
        raise UnauthorizedException("Refresh token has expired.", code="REFRESH_TOKEN_EXPIRED") from None
    except (jwt.InvalidTokenError, AttributeError, TypeError, ValueError, OverflowError):
        raise UnauthorizedException("Invalid refresh token.", code="INVALID_REFRESH_TOKEN") from None
