"""Regression tests for production deployment options (no cloud connections)."""

import base64
import json
import ssl

import pytest
from pydantic import ValidationError
from starlette.requests import Request

from app.core.config import DatabaseSettings, Settings
from app.core.exceptions import ForbiddenException
from app.modules.auth.browser import require_origin


DIRECT = "postgresql://test_user:synthetic%25value@ep-test.neon.tech/test"
POOLED = DIRECT.replace("ep-test.", "ep-test-pooler.")
SUPABASE = "postgresql://test_user:synthetic@db.project.supabase.co/test"
FRONTEND = "https://app.example.test"


def test_neon_dashboard_url_uses_system_trust_and_preserves_credentials() -> None:
    """Map a dashboard URL to asyncpg without forwarding libpq-only options."""
    settings = Settings(
        _env_file=None, ENVIRONMENT="production", DB_PROVIDER="neon",
        DATABASE_URL=POOLED + "?sslmode=require&channel_binding=require",
    )
    url, options = settings.database_connection()
    assert url.drivername == "postgresql+asyncpg"
    assert url.password == "synthetic%value"
    assert not url.query
    context = options["ssl"]
    assert isinstance(context, ssl.SSLContext)
    assert context.verify_mode == ssl.CERT_REQUIRED and context.check_hostname
    assert options["timeout"] == 10
    assert (settings.DB_POOL_SIZE, settings.DB_MAX_OVERFLOW, settings.DB_POOL_TIMEOUT) == (2, 0, 10)


def test_production_needs_explicit_database_and_disables_debug() -> None:
    """Never launch production using local defaults or with debugging enabled."""
    with pytest.raises(ValidationError, match="DATABASE_URL"):
        Settings(_env_file=None, ENVIRONMENT="production", SUPABASE_DATABASE_URL="")
    with pytest.raises(ValidationError, match="DEBUG"):
        Settings(_env_file=None, ENVIRONMENT="production", SUPABASE_DATABASE_URL=SUPABASE, DEBUG=True)
    with pytest.raises(ValidationError, match="FORWARDED_ALLOW_IPS"):
        Settings(
            _env_file=None, ENVIRONMENT="production",
            SUPABASE_DATABASE_URL=SUPABASE, FORWARDED_ALLOW_IPS="*",
        )


@pytest.mark.parametrize("dsn", [SUPABASE + "?sslmode=disable", "sqlite+aiosqlite:///:memory:"])
def test_production_refuses_insecure_database_options(dsn: str) -> None:
    """Reject insecure application DSNs without printing their values."""
    with pytest.raises(ValidationError) as error:
        Settings(_env_file=None, ENVIRONMENT="production", SUPABASE_DATABASE_URL=dsn)
    assert "synthetic" not in str(error.value)


def test_production_alembic_only_uses_the_direct_connection() -> None:
    """Migration configuration doesn't need JWT or Gmail secrets."""
    settings = DatabaseSettings(
        _env_file=None, ENVIRONMENT="production", DB_PROVIDER="neon",
        DATABASE_URL=POOLED, MIGRATION_DATABASE_URL=DIRECT,
    )
    url, options = settings.database_connection(migration=True)
    assert url.host == "ep-test.neon.tech"
    assert options["ssl"].check_hostname
    with pytest.raises(ValueError, match="MIGRATION_DATABASE_URL"):
        DatabaseSettings(
            _env_file=None, ENVIRONMENT="production", SUPABASE_MIGRATION_DATABASE_URL="",
        ).database_connection(migration=True)
    with pytest.raises(ValueError, match="direct"):
        DatabaseSettings(
            _env_file=None, MIGRATION_DATABASE_URL=POOLED,
        ).database_connection(migration=True)


def test_production_gmail_requires_retained_keyring_and_correct_returns() -> None:
    """An enabled OAuth integration must fail before launch if its deployment values are wrong."""
    config = {
        "ENVIRONMENT": "production", "SUPABASE_DATABASE_URL": SUPABASE,
        "BROWSER_SESSION_ORIGIN": FRONTEND, "GMAIL_OAUTH_ENABLED": True,
        "GOOGLE_OAUTH_CLIENT_ID": "synthetic-client", "GOOGLE_OAUTH_CLIENT_SECRET": "synthetic-secret",
        "GOOGLE_OAUTH_REDIRECT_URI": "https://api.example.test/api/v1/email-connections/gmail/callback",
        "GMAIL_ANGULAR_RETURN_URL": FRONTEND + "/settings/gmail",
        "GMAIL_ANDROID_RETURN_URL": "https://links.example.test/gmail",
        "AES_GCM_ACTIVE_KEY_ID": "retained", "AES_GCM_KEYS_JSON": "",
    }
    with pytest.raises(ValidationError, match="AES_GCM_KEYS_JSON"):
        Settings(_env_file=None, **config)
    config["AES_GCM_KEYS_JSON"] = json.dumps({"retained": base64.b64encode(bytes(32)).decode()})
    assert Settings(_env_file=None, **config).ENCRYPTION_PROVIDER == "aes_gcm"
    config["GMAIL_ANGULAR_RETURN_URL"] = "https://other.example.test/settings/gmail"
    with pytest.raises(ValidationError, match="GMAIL_ANGULAR_RETURN_URL"):
        Settings(_env_file=None, **config)


@pytest.mark.parametrize(
    ("origin", "marker", "permitted"),
    [(FRONTEND, "1", True), ("https://another.example.test", "1", False), (FRONTEND, "", False)],
)
def test_browser_session_through_render_proxy(origin: str, marker: str, permitted: bool) -> None:
    """Keep the origin/marker checks when the upstream Host differs from the frontend's."""
    settings = Settings(
        _env_file=None, ENVIRONMENT="production", SUPABASE_DATABASE_URL=SUPABASE,
        BROWSER_SESSION_ORIGIN=FRONTEND, CORS_ORIGINS=[FRONTEND, "https://another.example.test"],
    )
    request = Request({
        "type": "http", "scheme": "http", "path": "/api/v1/auth/browser/login",
        "headers": [
            (b"host", b"backend.onrender.com"), (b"origin", origin.encode()),
            (b"x-canopy-session", marker.encode()),
        ],
    })
    if permitted:
        require_origin(request, settings)
    else:
        with pytest.raises(ForbiddenException):
            require_origin(request, settings)
