"""Tests verifying centralized Pydantic settings and env parsing."""

import pytest
from pydantic import ValidationError

from app.core.config import Settings, parse_cors_origins

PRODUCTION_DSN = "postgresql://test_user:synthetic@db.project.supabase.co/testdb"


def test_settings_defaults() -> None:
    """Verify default settings values when initialized without overrides."""
    settings = Settings(
        DATABASE_URL="postgresql+asyncpg://postgres:postgres@localhost:5432/testdb"
    )
    assert settings.PROJECT_NAME == "Personal Finance Tracker"
    assert settings.VERSION == "1.0.0"
    assert settings.API_V1_STR == "/api/v1"
    assert settings.ACCESS_TOKEN_EXPIRE_MINUTES == 15
    assert settings.REFRESH_TOKEN_EXPIRE_DAYS == 7
    assert settings.DB_POOL_SIZE == 5
    assert "postgresql+asyncpg" in settings.async_database_url
    assert "+asyncpg" not in settings.sync_database_url


def test_cors_origins_parsing() -> None:
    """Verify comma-separated origins and list origins are parsed correctly."""
    # Comma-separated string
    parsed_str = parse_cors_origins("http://localhost:3000, https://myapp.com , ")
    assert parsed_str == ["http://localhost:3000", "https://myapp.com"]

    # List of strings
    parsed_list = parse_cors_origins(["http://localhost:4200", "http://localhost:8000"])
    assert parsed_list == ["http://localhost:4200", "http://localhost:8000"]

    # None / Empty
    assert parse_cors_origins(None) == []


@pytest.mark.parametrize("origin", ["*", "null", "http://example.test", "https://app.example.test/path"])
def test_production_cors_rejects_non_https_origins(origin: str) -> None:
    """Require an explicit, exact HTTPS origin for credentialed CORS."""
    with pytest.raises(ValidationError, match="CORS_ORIGINS"):
        Settings(
            _env_file=None, ENVIRONMENT="production", SUPABASE_DATABASE_URL=PRODUCTION_DSN,
            CORS_ORIGINS=[origin],
        )


def test_production_cors_defaults_to_same_origin(monkeypatch: pytest.MonkeyPatch) -> None:
    """Do not implicitly trust development origins in production."""
    monkeypatch.delenv("CORS_ORIGINS", raising=False)
    assert Settings(
        _env_file=None, ENVIRONMENT="production", SUPABASE_DATABASE_URL=PRODUCTION_DSN,
    ).CORS_ORIGINS == []
    assert Settings(
        _env_file=None, ENVIRONMENT="production", SUPABASE_DATABASE_URL=PRODUCTION_DSN,
        CORS_ORIGINS="https://app.example.test:8443",
    ).CORS_ORIGINS == ["https://app.example.test:8443"]


def test_computed_database_urls() -> None:
    """Verify URL generation from parts when DATABASE_URL is not provided."""
    settings = Settings(
        POSTGRES_SERVER="db.internal",
        POSTGRES_PORT=5433,
        POSTGRES_USER="db_user",
        POSTGRES_PASSWORD="secure_password",
        POSTGRES_DB="finance_prod",
        DATABASE_URL=None,
    )
    assert settings.async_database_url == (
        "postgresql+asyncpg://db_user:secure_password@db.internal:5433/finance_prod"
    )
    assert settings.sync_database_url == (
        "postgresql://db_user:secure_password@db.internal:5433/finance_prod"
    )


def test_generated_database_url_escapes_password() -> None:
    """Preserve credential characters through URL parsing and redact settings repr."""
    from sqlalchemy.engine import make_url

    password = "example@password:/?#%"
    settings = Settings(POSTGRES_PASSWORD=password, DATABASE_URL=None)

    assert make_url(settings.async_database_url).password == password
    assert password not in repr(settings)
