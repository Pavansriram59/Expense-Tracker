"""Provider-neutral OAuth interface and Google OAuth implementation."""

from dataclasses import dataclass, field
from typing import Protocol
from urllib.parse import urlencode

import httpx
from pydantic import BaseModel, Field, ValidationError

from app.core.exceptions import AppException

GOOGLE_GMAIL_SCOPE = "https://www.googleapis.com/auth/gmail.readonly"
GOOGLE_SCOPES = ("openid", GOOGLE_GMAIL_SCOPE)
GOOGLE_AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth"
GOOGLE_TOKEN_URL = "https://oauth2.googleapis.com/token"
GOOGLE_USERINFO_URL = "https://openidconnect.googleapis.com/v1/userinfo"
GOOGLE_REVOKE_URL = "https://oauth2.googleapis.com/revoke"


class ProviderUnavailable(AppException):
    """A temporary provider or key service failure."""

    def __init__(self) -> None:
        super().__init__("Email authorization service is unavailable.", "PROVIDER_UNAVAILABLE", 503)


class ProviderReauthRequired(AppException):
    """The connection needs fresh provider authorization."""

    def __init__(self) -> None:
        super().__init__("Reconnect Gmail to continue.", "PROVIDER_REAUTH_REQUIRED", 409)


@dataclass(frozen=True)
class ProviderTokens:
    """Provider credentials used only by the backend integration service."""

    access: str = field(repr=False)
    refresh: str | None = field(repr=False)
    expires_in: int
    refresh_expires_in: int | None


class EmailOAuthProvider(Protocol):
    """Authorization operations implementable by Gmail or a future provider."""

    name: str
    scopes: tuple[str, ...]

    def authorization_url(self, state: str, challenge: str) -> str:
        """Build the provider consent URL."""

    async def exchange(self, code: str, verifier: str) -> tuple[str, ProviderTokens]:
        """Exchange a code and resolve the provider's stable account identifier."""

    async def refresh(self, refresh_token: str) -> ProviderTokens:
        """Refresh provider credentials without user interaction."""

    async def revoke(self, refresh_token: str) -> None:
        """Revoke the provider authorization."""


class _TokenPayload(BaseModel):
    access_token: str = Field(min_length=1, max_length=3072, pattern=r"^[!-~]+$")
    refresh_token: str | None = Field(default=None, min_length=1, max_length=3072, pattern=r"^[!-~]+$")
    expires_in: int = Field(gt=0, le=86400)
    refresh_token_expires_in: int | None = Field(default=None, gt=0, le=315576000)
    token_type: str
    scope: str | None = None


class _GoogleSubject(BaseModel):
    sub: str = Field(min_length=1, max_length=255, pattern=r"^[!-~]+$")


def _provider_error(response: httpx.Response) -> object:
    try:
        payload = response.json()
    except ValueError:
        return None
    return payload.get("error") if isinstance(payload, dict) else None


class GoogleOAuthProvider:
    """Exchange and revoke credentials through official Google endpoints."""

    name = "gmail"
    scopes = GOOGLE_SCOPES

    def __init__(
        self, http: httpx.AsyncClient, client_id: str, client_secret: str, redirect_uri: str,
    ) -> None:
        self.http = http
        self.client_id = client_id
        self.client_secret = client_secret
        self.redirect_uri = redirect_uri

    def authorization_url(self, state: str, challenge: str) -> str:
        """Build a consent URL with offline access and S256 PKCE."""
        return GOOGLE_AUTH_URL + "?" + urlencode({
            "client_id": self.client_id, "redirect_uri": self.redirect_uri,
            "response_type": "code", "scope": " ".join(self.scopes),
            "state": state, "code_challenge": challenge, "code_challenge_method": "S256",
            "access_type": "offline", "prompt": "consent",
        })

    async def _request(self, method: str, url: str, **kwargs: dict[str, str]) -> httpx.Response:
        try:
            return await self.http.request(method, url, **kwargs)
        except httpx.RequestError:
            raise ProviderUnavailable() from None

    async def _tokens(self, data: dict[str, str], *, initial: bool) -> ProviderTokens:
        response = await self._request(
            "POST", GOOGLE_TOKEN_URL,
            data=data | {"client_id": self.client_id, "client_secret": self.client_secret},
        )
        if response.status_code == 400 and _provider_error(response) == "invalid_grant":
            if initial:
                raise AppException("Google rejected the authorization code.", "OAUTH_CODE_REJECTED", 400)
            raise ProviderReauthRequired()
        if response.status_code != 200:
            raise ProviderUnavailable()
        try:
            payload = _TokenPayload.model_validate_json(response.content)
        except ValidationError:
            raise ProviderUnavailable() from None
        if payload.token_type.lower() != "bearer":
            raise ProviderUnavailable()
        if initial or payload.scope is not None:
            if set((payload.scope or "").split()) != set(self.scopes):
                raise ProviderReauthRequired()
        if initial and not payload.refresh_token:
            raise ProviderReauthRequired()
        return ProviderTokens(
            payload.access_token, payload.refresh_token, payload.expires_in,
            payload.refresh_token_expires_in,
        )

    async def exchange(self, code: str, verifier: str) -> tuple[str, ProviderTokens]:
        """Resolve the stable Google subject without requesting profile or email data."""
        tokens = await self._tokens({
            "grant_type": "authorization_code", "code": code,
            "code_verifier": verifier, "redirect_uri": self.redirect_uri,
        }, initial=True)
        response = await self._request(
            "GET", GOOGLE_USERINFO_URL, headers={"Authorization": f"Bearer {tokens.access}"},
        )
        if response.status_code == 401:
            raise ProviderReauthRequired()
        if response.status_code != 200:
            raise ProviderUnavailable()
        try:
            subject = _GoogleSubject.model_validate_json(response.content).sub
        except ValidationError:
            raise ProviderUnavailable() from None
        return subject, tokens

    async def refresh(self, refresh_token: str) -> ProviderTokens:
        """Use Google's refresh grant."""
        return await self._tokens({
            "grant_type": "refresh_token", "refresh_token": refresh_token,
        }, initial=False)

    async def revoke(self, refresh_token: str) -> None:
        """Request revocation with the credential in the POST body."""
        response = await self._request("POST", GOOGLE_REVOKE_URL, data={"token": refresh_token})
        if response.status_code == 200:
            return
        if response.status_code == 400 and _provider_error(response) == "invalid_token":
            return
        raise ProviderUnavailable()
