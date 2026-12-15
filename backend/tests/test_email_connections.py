"""Mocked Google OAuth tests for Gmail connection management."""

import asyncio
import base64
import hashlib
import os
from collections.abc import AsyncIterator, Callable
from datetime import datetime, timedelta, timezone
from urllib.parse import parse_qs, urlsplit
from uuid import uuid4

import pytest
import pytest_asyncio
from boto3.session import Session
from botocore.stub import Stubber
from httpx import ASGITransport, AsyncClient, MockTransport, Request, Response
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncEngine, AsyncSession, async_sessionmaker

from app.core.config import Settings, get_settings
from app.db.session import get_db
from app.main import create_app
from app.modules.email_connections.models import ConnectedEmailAccount, EmailOAuthFlow
from app.modules.email_connections.providers import GOOGLE_SCOPES, GoogleOAuthProvider
from app.modules.email_connections.router import get_credential_vault, get_email_provider
from app.modules.email_connections.vault import KmsCredentialVault

BASE = "/api/v1/email-connections/gmail"
REDIRECT = f"https://api.example.test{BASE}/callback"
RETURN_WEB = "https://app.example.test/settings/gmail"
RETURN_ANDROID = "https://links.example.test/gmail"


class FakeVault:
    """Mock the managed key boundary without persisting any plaintext."""

    def __init__(self) -> None:
        self.values: dict[bytes, tuple[str, str]] = {}

    async def seal(self, value: str, binding: str) -> bytes:
        ciphertext = uuid4().bytes
        self.values[ciphertext] = value, binding
        return ciphertext

    async def open(self, ciphertext: bytes, binding: str) -> str:
        value, expected = self.values[ciphertext]
        assert expected == binding
        return value


class GoogleMock:
    """Return synthetic Google OAuth messages and capture the expected form operations."""

    def __init__(self) -> None:
        self.challenge = ""
        self.calls: list[str] = []
        self.exchange_error = False
        self.revoked = False
        self.revoke_error = False
        self.reduced_scopes = False
        self.rotate_refresh = False
        self.mailbox: Callable[[Request], Response] = lambda _: Response(200, json={})

    def respond(self, request: Request) -> Response:
        assert request.url.scheme == "https"
        if request.url.host == "gmail.googleapis.com":
            return self.mailbox(request)
        assert not request.url.query
        if request.url.path == "/v1/userinfo":
            assert request.url.host == "openidconnect.googleapis.com"
            assert request.headers["Authorization"] == "Bearer synthetic-access"
            return Response(200, json={"sub": "synthetic-google-subject"})
        assert request.url.host == "oauth2.googleapis.com"
        data = parse_qs(request.content.decode())
        if request.url.path == "/revoke":
            self.calls.append("revoke")
            assert data["token"][0] in {"synthetic-refresh", "replacement-refresh"}
            return Response(503 if self.revoke_error else 200, json={})
        assert request.url.path == "/token"
        grant = data["grant_type"][0]
        self.calls.append(grant)
        if grant == "authorization_code":
            assert data["redirect_uri"] == [REDIRECT]
            verifier = data["code_verifier"][0].encode()
            assert base64.urlsafe_b64encode(hashlib.sha256(verifier).digest()).decode().rstrip("=") == self.challenge
            if self.exchange_error:
                return Response(400, json={"error": "invalid_grant"})
        else:
            assert data["refresh_token"] == ["synthetic-refresh"]
            if self.revoked:
                return Response(400, json={"error": "invalid_grant"})
        payload = {
            "access_token": "synthetic-access" if grant == "authorization_code" else "new-access",
            "token_type": "Bearer",
            "expires_in": 3600,
            "scope": "openid" if self.reduced_scopes else " ".join(GOOGLE_SCOPES),
        }
        if grant == "authorization_code" or self.rotate_refresh:
            payload["refresh_token"] = "synthetic-refresh" if grant == "authorization_code" else "replacement-refresh"
        return Response(200, json=payload)


@pytest_asyncio.fixture(name="gmail")
async def gmail(test_engine: AsyncEngine) -> AsyncIterator[tuple[AsyncClient, GoogleMock]]:
    """Use the actual app and database with mocked Google HTTP responses and KMS."""
    app = create_app()
    sessions = async_sessionmaker(test_engine, expire_on_commit=False)
    google = GoogleMock()
    settings = Settings(
        GMAIL_IMPORT_ENABLED=True, GMAIL_ANGULAR_RETURN_URL=RETURN_WEB, GMAIL_ANDROID_RETURN_URL=RETURN_ANDROID,
    )

    async def database() -> AsyncIterator[AsyncSession]:
        async with sessions() as db:
            yield db
            await db.commit()

    async with AsyncClient(transport=MockTransport(google.respond)) as google_http:
        provider = GoogleOAuthProvider(google_http, "mock-client", "mock-secret", REDIRECT)
        vault = FakeVault()
        app.dependency_overrides.update({
            get_db: database,
            get_settings: lambda: settings,
            get_email_provider: lambda: provider,
            get_credential_vault: lambda: vault,
        })
        async with AsyncClient(transport=ASGITransport(app=app), base_url="https://api.example.test") as client:
            yield client, google


async def identity(client: AsyncClient) -> dict[str, str]:
    """Register and log in to the application using synthetic credentials."""
    credentials = {"email": f"{uuid4()}@example.com", "password": "synthetic-password"}
    registered = await client.post("/api/v1/auth/register", json=credentials | {"full_name": "Fixture"})
    assert registered.status_code == 201
    login = await client.post("/api/v1/auth/login", json=credentials)
    assert login.status_code == 200
    return {"Authorization": f"Bearer {login.json()['access_token']}"}


async def begin(
    client: AsyncClient, google: GoogleMock, headers: dict[str, str], platform: str = "angular",
) -> tuple[str, str]:
    """Start a connection and inspect the consent parameters."""
    response = await client.post(f"{BASE}/authorize", headers=headers, json={"platform": platform})
    assert response.status_code == 200
    url = urlsplit(response.json()["authorization_url"])
    assert url.hostname == "accounts.google.com"
    query = parse_qs(url.query)
    assert query["redirect_uri"] == [REDIRECT]
    assert query["code_challenge_method"] == ["S256"]
    assert query["scope"][0].split() == list(GOOGLE_SCOPES)
    google.challenge = query["code_challenge"][0]
    return response.json()["flow_id"], query["state"][0]


async def browser_return(client: AsyncClient, state: str) -> dict[str, str]:
    """Read the opaque result from an allowlisted return fragment."""
    response = await client.get(f"{BASE}/callback", params={"state": state, "code": "fixture-code"})
    assert response.status_code == 303
    assert response.headers["cache-control"] == "no-store"
    location = urlsplit(response.headers["location"])
    assert not location.query
    assert "fixture-code" not in response.headers["location"]
    return {key: value[0] for key, value in parse_qs(location.fragment).items()}


async def link(client: AsyncClient, google: GoogleMock, headers: dict[str, str]) -> Response:
    """Run a mocked Google consent flow to completion."""
    flow_id, state = await begin(client, google, headers)
    proof = await browser_return(client, state)
    return await client.post(f"{BASE}/complete", headers=headers, json={
        "flow_id": flow_id, "result": proof["result"],
    })


async def test_gmail_oauth_contract(client: AsyncClient) -> None:
    """Expose the six connection routes with the callback unauthenticated."""
    paths = (await client.get("/openapi.json")).json()["paths"]
    operations = {
        "authorize": "post", "callback": "get", "complete": "post",
        "status": "get", "disconnect": "delete", "sync": "post",
    }
    for name, method in operations.items():
        operation = paths[f"{BASE}/{name}"][method]
        assert bool(operation.get("security")) == (name != "callback")


async def test_feature_defaults_to_disabled(client: AsyncClient, test_settings: Settings) -> None:
    """Keep live Google traffic off in the default deployment."""
    test_settings.GMAIL_OAUTH_ENABLED = False
    response = await client.get(f"{BASE}/status", headers=await identity(client))
    assert response.status_code == 503 and response.json()["code"] == "GMAIL_DISABLED"
    sync = await client.post(f"{BASE}/sync")
    assert sync.status_code == 503 and sync.json()["code"] == "GMAIL_IMPORT_DISABLED"


async def test_link_encrypts_credentials_and_keeps_app_session(
    gmail: tuple[AsyncClient, GoogleMock], db_session: AsyncSession,
) -> None:
    """The callback alone cannot link and neither endpoint exposes provider tokens."""
    client, google = gmail
    headers = await identity(client)
    flow, state = await begin(client, google, headers)
    proof = await browser_return(client, state)
    assert google.calls == []
    assert (await client.get(f"{BASE}/status", headers=headers)).json()["status"] == "disconnected"
    payload = {"flow_id": flow, "result": proof["result"]}
    response = await client.post(f"{BASE}/complete", headers=headers, json=payload)
    assert response.status_code == 200
    assert response.json() == {"provider": "gmail", "status": "connected", "scopes": list(GOOGLE_SCOPES)}
    stored = await db_session.scalar(select(ConnectedEmailAccount))
    assert stored is not None and isinstance(stored.refresh_ciphertext, bytes)
    assert stored.refresh_ciphertext != b"synthetic-refresh"
    assert stored.access_ciphertext != b"synthetic-access"
    assert stored.subject_digest != "synthetic-google-subject"
    assert await db_session.scalar(select(EmailOAuthFlow)) is None
    assert (await client.post(f"{BASE}/complete", headers=headers, json=payload)).status_code == 404
    assert (await client.get("/api/v1/users/me", headers=headers)).status_code == 200
    sync = await client.post(f"{BASE}/sync", headers=headers)
    assert sync.status_code == 200 and sync.json()["status"] == "completed"
    assert google.calls == ["authorization_code"]


async def test_invalid_denied_and_expired_state(
    gmail: tuple[AsyncClient, GoogleMock], db_session: AsyncSession,
) -> None:
    """Reject bogus and stale state and consume denied consent without exchanging."""
    client, google = gmail
    headers = await identity(client)
    invalid = await client.get(f"{BASE}/callback", params={"state": "unknown"})
    assert invalid.status_code == 400 and "location" not in invalid.headers
    _, state = await begin(client, google, headers, "android")
    denied = await client.get(f"{BASE}/callback", params={"state": state, "error": "access_denied"})
    assert denied.status_code == 303 and denied.headers["location"].startswith(RETURN_ANDROID + "#")
    assert "status=denied" in denied.headers["location"]
    assert (await client.get(f"{BASE}/callback", params={"state": state, "code": "unused"})).status_code == 400
    _, state = await begin(client, google, headers)
    flow = await db_session.scalar(select(EmailOAuthFlow))
    assert flow is not None
    flow.expires_at = datetime.now(timezone.utc) - timedelta(seconds=1)
    await db_session.commit()
    assert (await client.get(f"{BASE}/callback", params={"state": state, "code": "unused"})).status_code == 400
    assert google.calls == []


@pytest.mark.parametrize(("error", "status", "code"), [
    ("exchange_error", 400, "OAUTH_CODE_REJECTED"),
    ("reduced_scopes", 409, "PROVIDER_REAUTH_REQUIRED"),
])
async def test_exchange_failure_consumes_result(
    gmail: tuple[AsyncClient, GoogleMock], error: str, status: int, code: str,
) -> None:
    """Reject invalid codes or incomplete grants and make the proof single use."""
    client, google = gmail
    headers = await identity(client)
    flow_id, state = await begin(client, google, headers)
    proof = await browser_return(client, state)
    setattr(google, error, True)
    data = {"flow_id": flow_id, "result": proof["result"]}
    failure = await client.post(f"{BASE}/complete", headers=headers, json=data)
    assert failure.status_code == status and failure.json()["code"] == code
    assert (await client.post(f"{BASE}/complete", headers=headers, json=data)).status_code == 404
    assert (await client.get(f"{BASE}/status", headers=headers)).json()["status"] == "disconnected"


async def test_cross_user_and_duplicate_link(gmail: tuple[AsyncClient, GoogleMock]) -> None:
    """Prevent cross-account completion and preserve the original link on duplicate consent."""
    client, google = gmail
    first, second = await identity(client), await identity(client)
    flow_id, state = await begin(client, google, first)
    proof = await browser_return(client, state)
    data = {"flow_id": flow_id, "result": proof["result"]}
    assert (await client.post(f"{BASE}/complete", headers=second, json=data)).status_code == 404
    assert (await client.post(f"{BASE}/complete", headers=first, json=data)).status_code == 200
    duplicate = await link(client, google, second)
    assert duplicate.status_code == 409 and duplicate.json()["code"] == "GMAIL_ACCOUNT_UNAVAILABLE"
    assert (await client.delete(f"{BASE}/disconnect", headers=second)).status_code == 204
    assert (await client.get(f"{BASE}/status", headers=first)).json()["status"] == "connected"
    assert "revoke" not in google.calls


@pytest.mark.parametrize("revoked", [False, True])
async def test_expired_access_refresh(
    gmail: tuple[AsyncClient, GoogleMock], db_session: AsyncSession, revoked: bool,
) -> None:
    """Refresh expired access or persist a reauthorization requirement after rejection."""
    client, google = gmail
    headers = await identity(client)
    assert (await link(client, google, headers)).status_code == 200
    stored = await db_session.scalar(select(ConnectedEmailAccount))
    assert stored is not None
    old_access, old_refresh = stored.access_ciphertext, stored.refresh_ciphertext
    stored.access_expires_at = datetime.now(timezone.utc) - timedelta(seconds=1)
    await db_session.commit()
    google.revoked = revoked
    google.rotate_refresh = True
    sync = await client.post(f"{BASE}/sync", headers=headers)
    await db_session.refresh(stored)
    if revoked:
        assert sync.status_code == 200 and sync.json()["status"] == "reauthorization_required"
        assert sync.json()["error_code"] == "PROVIDER_REAUTH_REQUIRED"
        assert stored.access_ciphertext is None and stored.status == "reauthorization_required"
    else:
        assert sync.status_code == 200 and sync.json()["status"] == "completed"
        assert stored.access_ciphertext != old_access and stored.refresh_ciphertext != old_refresh
    assert google.calls == ["authorization_code", "refresh_token"]


async def test_disconnect_retries_provider_revocation(
    gmail: tuple[AsyncClient, GoogleMock], db_session: AsyncSession,
) -> None:
    """Suspend access even when Google fails and erase the ciphertext after success."""
    client, google = gmail
    headers = await identity(client)
    assert (await link(client, google, headers)).status_code == 200
    google.revoke_error = True
    response = await client.delete(f"{BASE}/disconnect", headers=headers)
    assert response.status_code == 202
    assert (await client.get(f"{BASE}/status", headers=headers)).json()["status"] == "revocation_pending"
    assert (await client.post(f"{BASE}/sync", headers=headers)).status_code == 409
    google.revoke_error = False
    assert (await client.delete(f"{BASE}/disconnect", headers=headers)).status_code == 204
    assert (await client.get(f"{BASE}/status", headers=headers)).json()["status"] == "disconnected"
    stored = await db_session.scalar(select(ConnectedEmailAccount))
    assert stored is not None
    assert stored.access_ciphertext is stored.refresh_ciphertext is stored.subject_digest is None


async def test_vault_uses_kms_key_and_bound_context(monkeypatch: pytest.MonkeyPatch) -> None:
    """The real vault adapter sends the configured managed key and identical context."""
    key_arn = "arn:aws:kms:us-east-1:123456789012:key/00000000-0000-0000-0000-000000000000"
    kms = Session(aws_access_key_id="synthetic", aws_secret_access_key="synthetic").client(
        "kms", region_name="us-east-1",
    )
    monkeypatch.setattr("app.modules.email_connections.vault._client", lambda region: kms)
    vault = KmsCredentialVault(key_arn)
    binding = "email:gmail:synthetic-record:refresh"
    common = {"KeyId": key_arn, "EncryptionContext": {"binding": binding}}
    ciphertext = b"synthetic-ciphertext"
    with Stubber(kms) as stub:
        stub.add_response("encrypt", {"CiphertextBlob": ciphertext}, common | {"Plaintext": b"value"})
        stub.add_response("decrypt", {"Plaintext": b"value"}, common | {"CiphertextBlob": ciphertext})
        assert await vault.seal("value", binding) == ciphertext
        assert await vault.open(ciphertext, binding) == "value"
        stub.assert_no_pending_responses()


@pytest.mark.skipif(os.getenv("TEST_POSTGRES") != "1", reason="requires PostgreSQL row locking")
async def test_callback_cannot_be_replayed_concurrently(gmail: tuple[AsyncClient, GoogleMock]) -> None:
    """Only one simultaneous callback can consume the same state."""
    client, google = gmail
    _, state = await begin(client, google, await identity(client))
    params = {"state": state, "code": "fixture-code"}
    responses = await asyncio.gather(
        client.get(f"{BASE}/callback", params=params), client.get(f"{BASE}/callback", params=params),
    )
    assert sorted(response.status_code for response in responses) == [303, 400]
