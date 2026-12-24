"""Provider-selection regression tests; all connection strings are synthetic."""

import ssl
from unittest.mock import AsyncMock, Mock

import pytest
from pydantic import ValidationError

from app.core.config import DatabaseSettings, Settings
from app.db import session

NEON = "postgresql://sample:placeholder@ep-sample.neon.tech/postgres"
SUPABASE = "postgresql://sample.project:placeholder@aws-0-test.pooler.supabase.com:5432/postgres"
SUPABASE_DIRECT = "postgresql://sample:placeholder@db.project.supabase.co:5432/postgres"


@pytest.mark.parametrize(("provider", "runtime", "migration"), [
    ("neon", NEON.replace("ep-sample.", "ep-sample-pooler."), NEON),
    ("supabase", SUPABASE, SUPABASE_DIRECT),
    ("supabase", SUPABASE_DIRECT, SUPABASE),
])
def test_managed_runtime_and_alembic_select_only_active_provider(
    provider: str, runtime: str, migration: str,
) -> None:
    """Use only the selected provider and validate TLS for both roles."""
    selected = provider.upper()
    inactive = "SUPABASE" if provider == "neon" else "NEON"
    env = {
        "DB_PROVIDER": provider, "ENVIRONMENT": "production",
        f"{selected}_DATABASE_URL": runtime + "?sslmode=require",
        f"{selected}_MIGRATION_DATABASE_URL": migration,
        f"{inactive}_DATABASE_URL": "invalid",
        f"{inactive}_MIGRATION_DATABASE_URL": "invalid",
    }
    app_settings = Settings(_env_file=None, **env)
    alembic_settings = DatabaseSettings(_env_file=None, **env)
    url, options = app_settings.database_connection()
    direct, migration_options = alembic_settings.database_connection(migration=True)
    assert url.host in runtime and direct.host in migration
    assert url.drivername == direct.drivername == "postgresql+asyncpg"
    for args in (options, migration_options):
        assert args["ssl"].check_hostname
        assert args["ssl"].verify_mode == ssl.CERT_REQUIRED


def test_default_and_explicit_local_and_legacy_urls() -> None:
    """Keep local and existing Render configuration working."""
    for provider in (None, "local"):
        local = DatabaseSettings(
            _env_file=None, ENVIRONMENT="test", DB_PROVIDER=provider,
            POSTGRES_SERVER="db", DATABASE_URL=None,
        )
        assert local.database_connection()[0].host == "db"
    settings = Settings(_env_file=None, ENVIRONMENT="production", DB_PROVIDER="neon", DATABASE_URL=NEON)
    assert settings.database_connection()[0].host == "ep-sample.neon.tech"


def test_production_defaults_to_supabase_for_runtime_and_migrations() -> None:
    """Keep Supabase as the default even when Neon URLs are also configured."""
    config = {
        "DB_PROVIDER": None, "ENVIRONMENT": "production",
        "SUPABASE_DATABASE_URL": SUPABASE, "SUPABASE_MIGRATION_DATABASE_URL": SUPABASE_DIRECT,
        "NEON_DATABASE_URL": NEON, "NEON_MIGRATION_DATABASE_URL": NEON,
    }
    assert Settings(_env_file=None, **config).database_connection()[0].host == (
        "aws-0-test.pooler.supabase.com"
    )
    assert DatabaseSettings(_env_file=None, **config).database_connection(migration=True)[0].host == (
        "db.project.supabase.co"
    )
    config["SUPABASE_DATABASE_URL"] = ""
    with pytest.raises(ValidationError, match="SUPABASE_DATABASE_URL"):
        Settings(_env_file=None, **config)


def test_missing_or_wrong_provider_is_not_implicitly_replaced() -> None:
    """Do not substitute any other endpoint for missing or invalid config."""
    with pytest.raises(ValidationError, match="DB_PROVIDER"):
        DatabaseSettings(_env_file=None, DB_PROVIDER="unknown")
    with pytest.raises(ValidationError, match="SUPABASE_DATABASE_URL"):
        Settings(_env_file=None, ENVIRONMENT="production", DB_PROVIDER="supabase", DATABASE_URL=NEON)
    with pytest.raises(ValidationError, match="Neon PostgreSQL hostname"):
        Settings(_env_file=None, ENVIRONMENT="production", DB_PROVIDER="neon", DATABASE_URL=SUPABASE)
    with pytest.raises(ValueError, match="SUPABASE_MIGRATION_DATABASE_URL"):
        DatabaseSettings(
            _env_file=None, DB_PROVIDER="supabase", SUPABASE_DATABASE_URL=SUPABASE,
            MIGRATION_DATABASE_URL=NEON,
        ).database_connection(migration=True)


@pytest.mark.parametrize("dsn", [
    SUPABASE.replace(":5432", ":6543"), SUPABASE + "?sslmode=disable",
    "postgresql://sample@db.project.supabase.co/postgres", "invalid-placeholder",
])
def test_supabase_rejects_unsafe_or_invalid_settings_without_leaking(dsn: str) -> None:
    """Do not expose connection material in startup errors."""
    with pytest.raises(ValidationError) as error:
        Settings(_env_file=None, DB_PROVIDER="supabase", ENVIRONMENT="production",
                 SUPABASE_DATABASE_URL=dsn)
    assert "placeholder" not in str(error.value)


async def test_connection_failure_rolls_back_and_does_not_open_another_session(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """The request lifecycle never retries against an alternate database."""
    fake_session = AsyncMock()
    context = AsyncMock()
    context.__aenter__.return_value = fake_session
    open_session = Mock(return_value=context)
    monkeypatch.setattr(session, "AsyncSessionLocal", open_session)
    dependency = session.get_db()
    assert await anext(dependency) is fake_session
    with pytest.raises(ConnectionError, match="synthetic"):
        await dependency.athrow(ConnectionError("synthetic database outage"))
    open_session.assert_called_once()
    fake_session.rollback.assert_awaited_once()
    fake_session.close.assert_awaited_once()
    fake_session.commit.assert_not_awaited()


async def test_engine_initializes_without_contacting_selected_provider() -> None:
    """Initialize the production engine with a bounded pool and no database access."""
    settings = Settings(
        _env_file=None, ENVIRONMENT="production", DB_PROVIDER="supabase",
        SUPABASE_DATABASE_URL=SUPABASE,
    )
    engine = session.build_engine(settings)
    try:
        assert engine.url.host == "aws-0-test.pooler.supabase.com"
        assert engine.pool.size() == 2
        assert engine.sync_engine.hide_parameters
    finally:
        await engine.dispose()
