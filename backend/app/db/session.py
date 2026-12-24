"""SQLAlchemy 2.0 asynchronous engine and session management."""

import logging
from collections.abc import AsyncGenerator
from typing import Any

from sqlalchemy.ext.asyncio import (
    AsyncEngine,
    AsyncSession,
    async_sessionmaker,
    create_async_engine,
)
from sqlalchemy.pool import NullPool

from app.core.config import Settings, get_settings

logger = logging.getLogger(__name__)

def build_engine(settings: Settings) -> AsyncEngine:
    """Create one lazy engine for the selected database, without opening a connection."""
    url, connect_args = settings.database_connection()
    options: dict[str, Any] = {
        "echo": settings.DEBUG, "hide_parameters": True, "connect_args": connect_args,
    }
    if url.get_backend_name() == "sqlite":
        options["poolclass"] = NullPool
    else:
        options.update(
            pool_size=settings.DB_POOL_SIZE, max_overflow=settings.DB_MAX_OVERFLOW,
            pool_timeout=settings.DB_POOL_TIMEOUT, pool_pre_ping=True,
        )
    return create_async_engine(url, **options)


engine = build_engine(get_settings())

AsyncSessionLocal = async_sessionmaker(
    bind=engine,
    class_=AsyncSession,
    expire_on_commit=False,
    autocommit=False,
    autoflush=False,
)


async def get_db() -> AsyncGenerator[AsyncSession, None]:
    """Dependency that provides an asynchronous database session per request."""
    async with AsyncSessionLocal() as session:
        try:
            yield session
            await session.commit()
        except Exception:
            await session.rollback()
            raise
        finally:
            await session.close()


async def close_db_engine() -> None:
    """Dispose of the database engine and close all pooled connections."""
    logger.info("Disposing database engine connections...")
    await engine.dispose()
    logger.info("Database engine disposed.")
