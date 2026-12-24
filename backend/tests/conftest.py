"""Pytest fixtures for backend testing."""

import os
import secrets
from collections.abc import AsyncGenerator
from uuid import uuid4

import pytest
import pytest_asyncio
from httpx import ASGITransport, AsyncClient
from sqlalchemy.ext.asyncio import (
    AsyncEngine,
    AsyncSession,
    async_sessionmaker,
    create_async_engine,
)
from sqlalchemy.pool import NullPool, StaticPool
from sqlalchemy.schema import CreateSchema, DropSchema

# The application loads its environment settings on import.
os.environ.setdefault("SECRET_KEY", secrets.token_hex(32))

from app.core.config import Settings, get_settings  # noqa: E402
from app.db.base import Base  # noqa: E402
from app.db.session import get_db  # noqa: E402
from app.main import create_app  # noqa: E402


@pytest.fixture
def test_settings() -> Settings:
    """Override application settings for test environment."""
    return Settings(
        PROJECT_NAME="Personal Finance Tracker (Test)",
        ENVIRONMENT="test",
        DEBUG=True,
        SECRET_KEY=os.environ["SECRET_KEY"],
        DATABASE_URL="sqlite+aiosqlite:///:memory:",
    )


@pytest_asyncio.fixture
async def test_engine() -> AsyncGenerator[AsyncEngine, None]:
    """Isolate client tests in a PostgreSQL schema or an in-memory SQLite database."""
    schema = None
    if os.getenv("TEST_POSTGRES") == "1":
        schema = f"test_{uuid4().hex}"
        engine = create_async_engine(
            get_settings().async_database_url,
            connect_args={"server_settings": {"search_path": schema}},
            poolclass=NullPool,
            hide_parameters=True,
        )
    else:
        engine = create_async_engine("sqlite+aiosqlite:///:memory:", poolclass=StaticPool)
    try:
        async with engine.begin() as conn:
            if schema:
                await conn.execute(CreateSchema(schema))
            await conn.run_sync(Base.metadata.create_all)
        yield engine
    finally:
        if schema:
            async with engine.begin() as conn:
                await conn.execute(DropSchema(schema, cascade=True, if_exists=True))
        await engine.dispose()


@pytest_asyncio.fixture
async def db_session(test_engine: AsyncEngine) -> AsyncGenerator[AsyncSession, None]:
    """Provide an isolated database session per test function."""
    session_factory = async_sessionmaker(
        bind=test_engine,
        class_=AsyncSession,
        expire_on_commit=False,
    )
    async with session_factory() as session:
        yield session
        await session.rollback()


@pytest_asyncio.fixture
async def client(test_engine: AsyncEngine, test_settings: Settings) -> AsyncGenerator[AsyncClient, None]:
    """Provide an async test client with database dependency override."""
    app = create_app()

    # Override get_settings
    app.dependency_overrides[get_settings] = lambda: test_settings

    # Override get_db to use test engine
    test_session_factory = async_sessionmaker(
        bind=test_engine,
        class_=AsyncSession,
        expire_on_commit=False,
    )

    async def override_get_db() -> AsyncGenerator[AsyncSession, None]:
        async with test_session_factory() as session:
            try:
                yield session
                await session.commit()
            except Exception:
                await session.rollback()
                raise
            finally:
                await session.close()

    app.dependency_overrides[get_db] = override_get_db

    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as ac:
        yield ac
