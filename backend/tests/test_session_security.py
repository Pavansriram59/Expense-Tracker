"""Phase 2B token lifecycle, profile authorization, and abuse controls."""

import asyncio
import os
from datetime import datetime, timedelta, timezone
from uuid import uuid4

import jwt
import pytest
from httpx import AsyncClient
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.security import hash_token
from app.modules.auth.models import AuthSession, RefreshToken

AUTH = "/api/v1/auth"
PROFILE = "/api/v1/users/me"


async def register(client: AsyncClient) -> dict[str, str]:
    """Create a synthetic identity for an isolated test."""
    credentials = {"email": f"{uuid4()}@example.com", "password": "synthetic-password"}
    response = await client.post(f"{AUTH}/register", json=credentials | {"full_name": "Test User"})
    assert response.status_code == 201
    return credentials


async def login(client: AsyncClient, credentials: dict[str, str]) -> dict[str, str]:
    """Start a session for the supplied test account."""
    response = await client.post(f"{AUTH}/login", json=credentials)
    assert response.status_code == 200
    return response.json()


def bearer(token: str) -> dict[str, str]:
    """Build an authorization header for an access token."""
    return {"Authorization": f"Bearer {token}"}


async def test_refresh_rotates_signed_tokens_and_preserves_deadline(
    client: AsyncClient, db_session: AsyncSession
) -> None:
    """A successful exchange preserves the session and stores only token hashes."""
    initial = await login(client, await register(client))
    raw = initial["refresh_token"]
    claims = jwt.decode(raw, options={"verify_signature": False})
    assert claims["type"] == "refresh"
    response = await client.post(f"{AUTH}/refresh", json={"refresh_token": raw})
    assert response.status_code == 200
    assert response.headers["Cache-Control"] == "no-store"
    replacement = response.json()
    new_claims = jwt.decode(replacement["refresh_token"], options={"verify_signature": False})
    assert new_claims["sid"] == claims["sid"]
    assert new_claims["exp"] == claims["exp"]
    assert new_claims["jti"] != claims["jti"]
    rows = (await db_session.scalars(select(RefreshToken))).all()
    assert {(row.token_hash, row.revoked) for row in rows} == {
        (hash_token(raw), True), (hash_token(replacement["refresh_token"]), False)
    }
    assert (await client.get(PROFILE, headers=bearer(replacement["access_token"]))).status_code == 200


async def test_expired_refresh_token(client: AsyncClient, db_session: AsyncSession) -> None:
    """Refuse a token after its stored validity ends."""
    tokens = await login(client, await register(client))
    raw = tokens["refresh_token"]
    row = await db_session.scalar(select(RefreshToken).where(RefreshToken.token_hash == hash_token(raw)))
    assert row is not None
    row.expires_at = datetime.now(timezone.utc) - timedelta(seconds=1)
    await db_session.commit()
    response = await client.post(f"{AUTH}/refresh", json={"refresh_token": raw})
    assert response.status_code == 401 and response.json()["code"] == "REFRESH_TOKEN_EXPIRED"


async def test_session_expiry_blocks_both_credentials(
    client: AsyncClient, db_session: AsyncSession,
) -> None:
    """A database session deadline also applies to outstanding access JWTs."""
    tokens = await login(client, await register(client))
    session = await db_session.scalar(select(AuthSession))
    assert session is not None
    session.expires_at = datetime.now(timezone.utc) - timedelta(seconds=1)
    await db_session.commit()
    protected = await client.get(PROFILE, headers=bearer(tokens["access_token"]))
    assert protected.status_code == 401 and protected.json()["code"] == "SESSION_INACTIVE"
    refreshed = await client.post(f"{AUTH}/refresh", json={"refresh_token": tokens["refresh_token"]})
    assert refreshed.status_code == 401 and refreshed.json()["code"] == "REFRESH_TOKEN_EXPIRED"


async def test_logout_revokes_only_current_session(client: AsyncClient) -> None:
    """Invalidate both token types for the current device and leave the other signed in."""
    credentials = await register(client)
    first, other = await login(client, credentials), await login(client, credentials)
    assert (await client.post(f"{AUTH}/logout", headers=bearer(first["access_token"]))).status_code == 204
    blocked = await client.get(PROFILE, headers=bearer(first["access_token"]))
    assert blocked.status_code == 401 and blocked.json()["code"] == "SESSION_INACTIVE"
    response = await client.post(f"{AUTH}/refresh", json={"refresh_token": first["refresh_token"]})
    assert response.status_code == 401 and response.json()["code"] == "REFRESH_TOKEN_REVOKED"
    assert (await client.get(PROFILE, headers=bearer(other["access_token"]))).status_code == 200


async def test_replay_invalidates_replacement_access(client: AsyncClient) -> None:
    """Detect reuse and invalidate access tokens issued during the affected session."""
    tokens = await login(client, await register(client))
    payload = {"refresh_token": tokens["refresh_token"]}
    rotated = await client.post(f"{AUTH}/refresh", json=payload)
    assert rotated.status_code == 200
    replay = await client.post(f"{AUTH}/refresh", json=payload)
    assert replay.status_code == 401 and replay.json()["code"] == "TOKEN_REUSE_DETECTED"
    replacement = await client.get(PROFILE, headers=bearer(rotated.json()["access_token"]))
    assert replacement.status_code == 401 and replacement.json()["code"] == "SESSION_INACTIVE"


@pytest.mark.skipif(os.getenv("TEST_POSTGRES") != "1", reason="requires PostgreSQL row locks")
async def test_concurrent_refresh_has_one_winner_and_revokes_family(client: AsyncClient) -> None:
    """Two concurrent requests cannot both issue replacements for one refresh token."""
    tokens = await login(client, await register(client))
    payload = {"refresh_token": tokens["refresh_token"]}
    responses = await asyncio.gather(
        client.post(f"{AUTH}/refresh", json=payload), client.post(f"{AUTH}/refresh", json=payload)
    )
    winner, replay = sorted(responses, key=lambda response: response.status_code)
    assert winner.status_code == 200
    assert replay.status_code == 401 and replay.json()["code"] == "TOKEN_REUSE_DETECTED"
    blocked = await client.get(PROFILE, headers=bearer(winner.json()["access_token"]))
    assert blocked.status_code == 401


async def test_cross_user_session_and_profile_access(client: AsyncClient) -> None:
    """A caller cannot revoke another account's session or select its profile."""
    first = await login(client, await register(client))
    second = await login(client, await register(client))
    first_headers, second_headers = bearer(first["access_token"]), bearer(second["access_token"])
    target = await client.get(PROFILE, headers=second_headers)
    wrong_session = await client.post(
        f"{AUTH}/logout", headers=first_headers, json={"refresh_token": second["refresh_token"]}
    )
    assert wrong_session.status_code == 404
    wrong_profile = await client.patch(
        PROFILE, headers=first_headers, json={"id": target.json()["id"], "full_name": "Wrong account"}
    )
    assert wrong_profile.status_code == 422
    assert (await client.get(PROFILE, headers=second_headers)).json() == target.json()
    assert (await client.get(PROFILE, headers=first_headers)).status_code == 200


@pytest.mark.parametrize("payload", [{"full_name": " "}, {"full_name": "A\u0000B"},
                                    {"base_currency": "€€€"}, {"full_name": None}])
async def test_invalid_profile_update(client: AsyncClient, payload: dict[str, object]) -> None:
    """Reject invalid profile fields, including null or non-ASCII currency."""
    tokens = await login(client, await register(client))
    response = await client.patch(PROFILE, headers=bearer(tokens["access_token"]), json=payload)
    assert response.status_code == 422 and response.json()["code"] == "VALIDATION_ERROR"


async def test_profile_and_refresh_require_correct_credentials(client: AsyncClient) -> None:
    """Neither anonymously requested profiles nor tokens used for the wrong purpose work."""
    assert (await client.patch(PROFILE, json={"full_name": "Unauthorized"})).status_code == 401
    tokens = await login(client, await register(client))
    assert (await client.get(PROFILE, headers=bearer(tokens["refresh_token"]))).status_code == 401
    switched = await client.post(f"{AUTH}/refresh", json={"refresh_token": tokens["access_token"]})
    assert switched.status_code == 401 and switched.json()["code"] == "INVALID_REFRESH_TOKEN"


async def test_login_rate_limit_persists_failures_across_aliases(
    client: AsyncClient, monkeypatch: pytest.MonkeyPatch,
) -> None:
    """Throttle failed login requests consistently across both route prefixes."""
    monkeypatch.setattr("app.modules.auth.rate_limit.time", lambda: 1000)
    for index in range(12):
        path = f"{AUTH}/login" if index % 2 else "/v1/auth/login"
        response = await client.post(path, json={"email": "missing@example.com", "password": ""})
        assert response.status_code == 422
    throttled = await client.post(
        f"{AUTH}/login", json={"email": "missing@example.com", "password": "synthetic-password"}
    )
    assert throttled.status_code == 429 and throttled.json()["code"] == "RATE_LIMITED"
    assert 1 <= int(throttled.headers["Retry-After"]) <= 60
    monkeypatch.setattr("app.modules.auth.rate_limit.time", lambda: 1021)
    available = await client.post(f"{AUTH}/login", json={"email": "missing@example.com", "password": ""})
    assert available.status_code == 422
