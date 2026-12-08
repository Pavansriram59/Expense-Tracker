"""Database-backed authentication request budgets."""

import hmac
import secrets
from collections.abc import Awaitable, Callable
from time import time

from fastapi import Depends, Request
from sqlalchemy import delete, select
from sqlalchemy.dialects.postgresql import insert as postgres_insert
from sqlalchemy.dialects.sqlite import insert as sqlite_insert
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import get_settings
from app.core.exceptions import RateLimitedException
from app.db.session import get_db
from app.modules.auth.models import AuthRateBucket

_RATE_KEY = hmac.digest(
    get_settings().SECRET_KEY.encode(), b"finance-tracker:rate-limit:v1", "sha256",
)


async def _prune_expired(db: AsyncSession, now: int) -> None:
    if secrets.randbelow(64) != 0:
        return
    expired = (
        select(AuthRateBucket.key)
        .where(AuthRateBucket.expires_at <= now)
        .order_by(AuthRateBucket.expires_at, AuthRateBucket.key)
        .limit(512)
    )
    await db.execute(delete(AuthRateBucket).where(AuthRateBucket.key.in_(expired)))


def rate_limit(action: str, limit: int, window_seconds: int) -> Callable[..., Awaitable[None]]:
    """Create a dependency that reserves an attempt before authentication."""

    async def check_budget(request: Request, db: AsyncSession = Depends(get_db)) -> None:
        now = int(time())
        expires_at = (now // window_seconds + 1) * window_seconds
        address = request.client.host if request.client else "unknown"
        key = hmac.new(_RATE_KEY, f"{action}:{expires_at}:{address}".encode(), "sha256").hexdigest()
        insert = sqlite_insert if db.get_bind().dialect.name == "sqlite" else postgres_insert
        statement = (
            insert(AuthRateBucket)
            .values(key=key, expires_at=expires_at, attempts=1)
            .on_conflict_do_update(
                index_elements=[AuthRateBucket.key],
                set_={"attempts": AuthRateBucket.attempts + 1},
                where=AuthRateBucket.attempts < limit,
            )
            .returning(AuthRateBucket.attempts)
        )
        await _prune_expired(db, now)
        attempts = await db.scalar(statement)
        await db.commit()
        if attempts is None:
            raise RateLimitedException(max(1, expires_at - int(time())))

    return check_budget
