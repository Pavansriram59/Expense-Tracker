"""Contracts, HTTP behavior and real PostgreSQL candidate persistence."""

import os
from collections.abc import AsyncIterator
from decimal import Decimal
from io import StringIO
from uuid import uuid4

import pytest
import pytest_asyncio
from alembic import command
from alembic.config import Config
from httpx import AsyncClient
from pydantic import ValidationError
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine
from sqlalchemy.pool import NullPool
from sqlalchemy.schema import CreateSchema, DropSchema

from app.core.config import get_settings
from app.modules.ingestion.contracts import (
    Facts,
    SourceMetadata,
    normalize,
    possible_match,
)
from app.modules.ingestion.repository import CandidateRepository
from app.modules.ingestion.service import (
    StructuredAdapter,
    android_sms,
    gmail,
    ingest,
    manual,
)
from app.modules.users.models import User

FACTS = dict(
    amount="0.01",
    currency="inr",
    direction="debit",
    timestamp="2027-01-01T12:00:00+05:30",
    merchant="Test merchant",
    external_reference="ref-1",
    account_reference="acct-1",
)


@pytest.mark.parametrize(
    "adapter", [manual, android_sms, gmail, StructuredAdapter("future_email")]
)
def test_adapter_contract(adapter: StructuredAdapter) -> None:
    """All adapters emit the same validated representation."""
    item = normalize(adapter, (Facts(**FACTS), Decimal("0.8")))
    assert item.source == adapter.source
    assert item.currency == "INR" and item.amount == Decimal("0.01")
    assert item.timestamp.isoformat() == "2027-01-01T06:30:00+00:00"
    assert possible_match(item, normalize(gmail, (Facts(**FACTS), Decimal("0.9"))))
    assert not possible_match(
        item, item.model_copy(update={"external_reference": None})
    )


@pytest.mark.parametrize(
    "override",
    [
        {"amount": 0.1},
        {"amount": "-1"},
        {"amount": "0.001"},
        {"timestamp": "2027-01-01T12:00:00"},
        {"raw_body": "synthetic"},
    ],
)
def test_invalid_facts(override: dict) -> None:
    with pytest.raises(ValidationError):
        Facts.model_validate(FACTS | override)


async def test_manual_http_submission(client: AsyncClient) -> None:
    path = "/api/v1/transaction-candidates/manual"
    payload = {"facts": FACTS, "delivery_id": "local-1"}
    assert (await client.post(path, json=payload)).status_code == 401
    identity = {"email": "ingest@example.com", "password": "Password123!"}
    await client.post(
        "/api/v1/auth/register", json=identity | {"full_name": "Ingestion Test"}
    )
    token = (await client.post("/api/v1/auth/login", json=identity)).json()[
        "access_token"
    ]
    headers = {"Authorization": f"Bearer {token}"}
    first = await client.post(path, headers=headers, json=payload)
    assert first.status_code == 200 and first.json()["status"] == "pending_review"
    assert (
        await client.post(path, headers=headers, json=payload)
    ).json() == first.json()
    payload["facts"] = FACTS | {"amount": "1.00"}
    assert (await client.post(path, headers=headers, json=payload)).status_code == 409


@pytest_asyncio.fixture
async def migrated_session() -> AsyncIterator[AsyncSession]:
    """Run all Alembic revisions in an isolated schema, not the developer's default schema."""
    name = "ingestion_migration_" + uuid4().hex
    sql = StringIO()
    command.upgrade(Config("alembic.ini", output_buffer=sql), "head", sql=True)
    engine = create_async_engine(
        get_settings().async_database_url, poolclass=NullPool, hide_parameters=True,
        connect_args={"server_settings": {"search_path": name}},
    )
    try:
        async with engine.begin() as connection:
            await connection.execute(CreateSchema(name))
        try:
            async with engine.connect() as connection:
                raw = await connection.get_raw_connection()
                await raw.driver_connection.execute(sql.getvalue())
            async with async_sessionmaker(engine)() as db:
                yield db
        finally:
            async with engine.begin() as connection:
                await connection.execute(DropSchema(name, cascade=True))
    finally:
        await engine.dispose()


@pytest.mark.skipif(os.getenv("TEST_POSTGRES") != "1", reason="requires migrated PostgreSQL")
async def test_postgres_batch_and_owner_isolation(migrated_session: AsyncSession) -> None:
    db = migrated_session
    owners = [
        User(email=f"{uuid4()}@example.test", hashed_password="unused", full_name="Test")
        for _ in range(2)
    ]
    db.add_all(owners)
    await db.flush()
    batch = uuid4()
    metadata = SourceMetadata(namespace="mailbox-1", delivery_id="message-1", import_batch_id=batch)
    store = CandidateRepository(db)
    payload = (Facts(**FACTS), Decimal("0.75"))
    first = await ingest(owners[0].id, gmail, payload, metadata, store)
    assert await ingest(owners[0].id, gmail, payload, metadata, store) == first
    second = await ingest(owners[1].id, gmail, payload, metadata, store)
    assert second != first
    assert await store.batch_candidates(owners[0].id, batch) == [first]
