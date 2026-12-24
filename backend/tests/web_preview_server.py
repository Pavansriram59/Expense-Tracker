"""Loopback-only browser integration server backed by a disposable PostgreSQL schema."""

from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from uuid import uuid4

import uvicorn
from fastapi import FastAPI
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine
from sqlalchemy.pool import NullPool
from sqlalchemy.schema import CreateSchema, DropSchema

from app.core.config import get_settings
from app.db.base import Base
from app.db.session import get_db
from app.main import create_app


def build_test_server() -> FastAPI:
    """Isolate browser writes and use FastAPI's actual routes and services."""
    app = create_app()
    settings = get_settings()
    if not settings.async_database_url.startswith("postgresql+asyncpg:"):
        raise RuntimeError("Browser integration evidence requires local PostgreSQL.")
    schema = "web_test_" + uuid4().hex
    engine = create_async_engine(
        settings.async_database_url, connect_args={"server_settings": {"search_path": schema}},
        poolclass=NullPool, hide_parameters=True,
    )
    sessions = async_sessionmaker(engine, expire_on_commit=False)
    original = app.router.lifespan_context

    @asynccontextmanager
    async def lifespan(application: FastAPI) -> AsyncIterator[None]:
        """Create and clean up only the random test schema."""
        async with engine.begin() as connection:
            await connection.execute(CreateSchema(schema))
            await connection.run_sync(Base.metadata.create_all)
        try:
            async with original(application):
                yield
        finally:
            async with engine.begin() as connection:
                await connection.execute(DropSchema(schema, cascade=True))
            await engine.dispose()

    async def database() -> AsyncIterator[AsyncSession]:
        """Give each request a real transaction in the test schema."""
        async with sessions() as session:
            try:
                yield session
                await session.commit()
            except Exception:
                await session.rollback()
                raise

    app.router.lifespan_context = lifespan
    app.dependency_overrides[get_db] = database
    return app


if __name__ == "__main__":
    uvicorn.run(build_test_server(), host="127.0.0.1", port=8000, access_log=False)
