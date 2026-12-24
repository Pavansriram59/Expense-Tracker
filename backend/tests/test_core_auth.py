"""Phase 2A coverage for password storage, access tokens, and the auth API."""

import asyncio
import os
import secrets
from datetime import datetime, timedelta, timezone
from uuid import UUID, uuid4

import bcrypt
import jwt
import pytest
from httpx import ASGITransport, AsyncClient
from pydantic import ValidationError
from sqlalchemy import delete, func, select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine

from app.core.config import Settings, get_settings
from app.core.security import hash_password, verify_password
from app.db.session import close_db_engine
from app.main import app
from app.modules.users.models import User

REGISTER = "/api/v1/auth/register"
LOGIN = "/api/v1/auth/login"
PROTECTED = "/api/v1/users/me"


async def test_argon2id_uses_unique_salts_and_preserves_passwords() -> None:
    """Round trip long passwords without truncation and safely reject bad hashes."""
    password = " " + "ü" * 75 + "A "
    first_hash = await hash_password(password)
    second_hash = await hash_password(password)
    assert first_hash.startswith("$argon2id$")
    assert first_hash != second_hash
    assert await verify_password(password, first_hash)
    assert not await verify_password(password.replace("A", "B"), first_hash)
    assert not await verify_password(password, "$argon2id$invalid")
    assert not await verify_password(password, "unrecognized")


async def test_registration_login_and_protected_access(
    client: AsyncClient, db_session: AsyncSession
) -> None:
    """Store only a hash and issue a short-lived bearer token for the registered UUID."""
    password = "  long-password-🔐  "
    registered = await client.post(
        REGISTER,
        json={"email": "  ALICE@EXAMPLE.COM  ", "password": password, "full_name": " Alice "},
    )
    assert registered.status_code == 201
    data = registered.json()
    user_id = UUID(data["id"])
    assert (data["email"], data["full_name"], data["is_active"], data["is_verified"]) == (
        "alice@example.com", "Alice", True, False
    )
    assert data["created_at"] and data["updated_at"]
    assert "hashed_password" not in data and "password" not in data
    user = await db_session.get(User, user_id)
    assert user is not None and user.hashed_password.startswith("$argon2id$")
    assert await verify_password(password, user.hashed_password)

    response = await client.post(LOGIN, json={"email": " Alice@Example.com ", "password": password})
    assert response.status_code == 200
    tokens = response.json()
    assert tokens["token_type"] == "bearer"
    assert response.headers["Cache-Control"] == "no-store"
    claims = jwt.decode(tokens["access_token"], get_settings().SECRET_KEY, algorithms=["HS256"])
    assert claims["type"] == "access" and claims["sub"] == str(user_id)
    assert claims["exp"] - claims["iat"] == tokens["expires_in"] == 900
    assert "email" not in claims
    protected = await client.get(PROTECTED, headers={"Authorization": f"Bearer {tokens['access_token']}"})
    assert protected.status_code == 200 and protected.json()["id"] == str(user_id)


async def test_login_upgrades_existing_bcrypt_password(
    client: AsyncClient, db_session: AsyncSession
) -> None:
    """Keep existing accounts usable and migrate the hash on successful login."""
    password = "legacy-test-password"
    user = User(
        email="legacy@example.com",
        full_name="Legacy User",
        hashed_password=bcrypt.hashpw(password.encode(), bcrypt.gensalt(rounds=4)).decode(),
    )
    db_session.add(user)
    await db_session.commit()
    response = await client.post(LOGIN, json={"email": user.email, "password": password})
    assert response.status_code == 200
    await db_session.refresh(user)
    assert user.hashed_password.startswith("$argon2id$")
    assert await verify_password(password, user.hashed_password)


async def test_duplicate_and_invalid_credentials_redact_input(
    client: AsyncClient, caplog: pytest.LogCaptureFixture
) -> None:
    """Use generic errors and a shared envelope without logging credential values."""
    email = "duplicate-private@example.com"
    password = "synthetic-private-password"
    payload = {"email": email, "password": password, "full_name": "First User"}
    assert (await client.post(REGISTER, json=payload)).status_code == 201
    duplicate = await client.post(REGISTER, json=payload | {"email": email.upper()})
    unknown = await client.post(LOGIN, json={"email": "missing@example.com", "password": password})
    wrong = await client.post(LOGIN, json={"email": email, "password": "incorrect"})
    assert duplicate.status_code == 409 and duplicate.json()["code"] == "EMAIL_ALREADY_EXISTS"
    assert unknown.status_code == wrong.status_code == 401
    assert unknown.json()["code"] == wrong.json()["code"] == "INVALID_CREDENTIALS"
    assert unknown.json()["detail"] == wrong.json()["detail"]
    for response in (duplicate, unknown, wrong):
        assert set(response.json()) == {"code", "detail", "errors", "request_id"}
        assert email not in response.text and password not in response.text
    assert email not in caplog.text and password not in caplog.text


@pytest.mark.parametrize(
    ("updates", "algorithm", "status", "code"),
    [
        ({"exp": 0}, "HS256", 401, "TOKEN_EXPIRED"),
        ({"type": "refresh"}, "HS256", 401, "INVALID_TOKEN_TYPE"),
        ({"sub": "not-a-uuid"}, "HS256", 401, "INVALID_TOKEN_FORMAT"),
        ({"iat": []}, "HS256", 401, "INVALID_TOKEN"),
        ({"exp": None}, "HS256", 401, "INVALID_TOKEN"),
        ({}, "HS512", 401, "INVALID_TOKEN"),
        ({}, "HS256", 401, "USER_NOT_FOUND"),
    ],
)
async def test_protected_endpoint_rejects_invalid_tokens(
    client: AsyncClient, updates: dict[str, object], algorithm: str, status: int, code: str
) -> None:
    """Validate signature algorithm, expiry, token purpose, and user identity."""
    now = datetime.now(timezone.utc)
    claims = {
        "sub": str(uuid4()),
        "type": "access",
        "iat": now,
        "nbf": now,
        "exp": now + timedelta(minutes=15),
    }
    token = jwt.encode(claims | updates, get_settings().SECRET_KEY, algorithm=algorithm)
    response = await client.get(PROTECTED, headers={"Authorization": f"Bearer {token}"})
    assert response.status_code == status
    assert response.json()["code"] == code
    assert response.headers["WWW-Authenticate"] == "Bearer"


@pytest.mark.parametrize("authorization", [None, "Basic dGVzdA==", "Bearer invalid.token.value"])
async def test_protected_endpoint_requires_bearer(
    client: AsyncClient, authorization: str | None
) -> None:
    """Return a bearer challenge for absent or malformed credentials."""
    headers = {"Authorization": authorization} if authorization else {}
    response = await client.get(PROTECTED, headers=headers)
    assert response.status_code == 401
    assert response.headers["WWW-Authenticate"] == "Bearer"


async def test_protected_endpoint_rejects_wrong_signature(client: AsyncClient) -> None:
    """Reject tokens signed with a different key even when their claims are valid."""
    now = datetime.now(timezone.utc)
    claims = {
        "sub": str(uuid4()),
        "type": "access",
        "iat": now,
        "nbf": now,
        "exp": now + timedelta(minutes=15),
    }
    token = jwt.encode(claims, secrets.token_hex(32), algorithm="HS256")
    response = await client.get(PROTECTED, headers={"Authorization": f"Bearer {token}"})
    assert response.status_code == 401 and response.json()["code"] == "INVALID_TOKEN"


async def test_inactive_account_cannot_login_or_use_existing_token(
    client: AsyncClient, db_session: AsyncSession
) -> None:
    """Apply account status both at login and on subsequent protected requests."""
    credentials = {"email": "inactive@example.com", "password": "example-password"}
    registered = await client.post(REGISTER, json=credentials | {"full_name": "Inactive User"})
    assert registered.status_code == 201
    login = await client.post(LOGIN, json=credentials)
    assert login.status_code == 200
    user = await db_session.get(User, UUID(registered.json()["id"]))
    assert user is not None
    user.is_active = False
    await db_session.commit()

    blocked_login = await client.post(LOGIN, json=credentials)
    assert blocked_login.status_code == 403 and blocked_login.json()["code"] == "USER_DEACTIVATED"
    headers = {"Authorization": f"Bearer {login.json()['access_token']}"}
    blocked_access = await client.get(PROTECTED, headers=headers)
    assert blocked_access.status_code == 403 and blocked_access.json()["code"] == "USER_INACTIVE"


@pytest.mark.parametrize(
    ("path", "changes", "field"),
    [
        (REGISTER, {"email": "not-an-email"}, "email"),
        (REGISTER, {"password": "short"}, "password"),
        (REGISTER, {"password": "a" * 129}, "password"),
        (REGISTER, {"full_name": "  "}, "full_name"),
        (REGISTER, {"full_name": "A\u0000B"}, "full_name"),
        (REGISTER, {"base_currency": "€€€"}, "base_currency"),
        (LOGIN, {"password": "a" * 129}, "password"),
        (LOGIN, {"password": {"credential": "synthetic-sensitive-input"}}, "password"),
    ],
)
async def test_invalid_auth_payload_is_sanitized(
    client: AsyncClient, path: str, changes: dict[str, object], field: str
) -> None:
    """Return field-level validation errors for invalid input without echoing it."""
    payload = {"email": "payload@example.com", "password": "example-password"}
    if path == REGISTER:
        payload["full_name"] = "Example"
    response = await client.post(path, json=payload | changes)
    assert response.status_code == 422
    assert response.json()["code"] == "VALIDATION_ERROR"
    assert field in {error["field"] for error in response.json()["errors"]}
    assert "synthetic-sensitive-input" not in response.text


def test_settings_require_a_supplied_signing_key(monkeypatch: pytest.MonkeyPatch) -> None:
    """Reject missing or undersized HS256 signing keys."""
    monkeypatch.delenv("SECRET_KEY", raising=False)
    with pytest.raises(ValidationError, match="SECRET_KEY"):
        Settings(_env_file=None)
    with pytest.raises(ValidationError, match="SECRET_KEY"):
        Settings(_env_file=None, SECRET_KEY="test-too-short")


def test_auth_openapi_documents_bearer_and_error_responses() -> None:
    """Advertise JSON login and a JWT bearer scheme that Swagger UI can use."""
    schema = app.openapi()
    paths = schema["paths"]
    assert {"201", "409", "422"} <= paths[REGISTER]["post"]["responses"].keys()
    login = paths[LOGIN]["post"]
    assert {"200", "401", "403", "422"} <= login["responses"].keys()
    assert "application/json" in login["requestBody"]["content"]
    [security] = paths[PROTECTED]["get"]["security"]
    [scheme] = security.keys()
    assert schema["components"]["securitySchemes"][scheme]["scheme"] == "bearer"


@pytest.mark.skipif(os.getenv("TEST_POSTGRES") != "1", reason="requires migrated PostgreSQL")
async def test_postgres_registration_race() -> None:
    """Verify concurrent same-email registration through the real API and database."""
    engine = create_async_engine(get_settings().async_database_url, hide_parameters=True)
    sessions = async_sessionmaker(engine)
    email = f"{uuid4()}@example.com"
    payload = {"email": email, "full_name": "Concurrent User", "password": "example-password"}
    try:
        transport = ASGITransport(app=app)
        async with AsyncClient(transport=transport, base_url="http://test") as client:
            responses = await asyncio.gather(
                client.post(REGISTER, json=payload),
                client.post(REGISTER, json=payload | {"email": email.upper()}),
            )
        assert sorted(response.status_code for response in responses) == [201, 409]
        async with sessions() as db:
            users = await db.scalars(select(User).where(func.lower(User.email) == email))
            [user] = users.all()
            assert user.email == email
    finally:
        await close_db_engine()
        async with sessions.begin() as db:
            await db.execute(delete(User).where(func.lower(User.email) == email))
        await engine.dispose()
