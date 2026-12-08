"""HTTP entry points for Gmail connection management."""

from collections.abc import AsyncIterator
from typing import Annotated

import httpx
from fastapi import APIRouter, Depends, Response
from fastapi.responses import RedirectResponse
from sqlalchemy.ext.asyncio import AsyncSession

from app.api.deps import AuthenticatedUser, get_authenticated_user
from app.core.config import Settings, get_settings
from app.core.exceptions import AppException
from app.db.session import get_db
from app.modules.auth.rate_limit import rate_limit
from app.modules.auth.schemas import AuthErrorResponse

from .flows import EmailAuthorization
from .providers import GoogleOAuthProvider
from .schemas import AuthorizationRequest, AuthorizationResponse, CompletionRequest, ConnectionStatus
from .service import EmailConnections
from .vault import KmsCredentialVault

router = APIRouter(prefix="/email-connections/gmail", tags=["email-connections"])
_PRIVATE_HEADERS = {"Cache-Control": "no-store", "Referrer-Policy": "no-referrer"}
_ERROR = {"model": AuthErrorResponse}


async def get_email_provider(
    settings: Settings = Depends(get_settings),
) -> AsyncIterator[GoogleOAuthProvider]:
    """Construct a Google client when the integration is enabled."""
    if not settings.GMAIL_OAUTH_ENABLED:
        raise AppException("Gmail integration is disabled.", "GMAIL_DISABLED", 503)
    async with httpx.AsyncClient(timeout=5, follow_redirects=False, trust_env=False) as http:
        yield GoogleOAuthProvider(
            http, settings.GOOGLE_OAUTH_CLIENT_ID, settings.GOOGLE_OAUTH_CLIENT_SECRET.get_secret_value(),
            settings.GOOGLE_OAUTH_REDIRECT_URI,
        )


def get_credential_vault(settings: Settings = Depends(get_settings)) -> KmsCredentialVault:
    """Resolve the configured managed key without holding its key material."""
    return KmsCredentialVault(settings.GMAIL_KMS_KEY_ARN)


def get_connections(
    provider: GoogleOAuthProvider = Depends(get_email_provider),
    vault: KmsCredentialVault = Depends(get_credential_vault),
) -> EmailConnections:
    """Construct the provider-neutral connection service."""
    return EmailConnections(provider, vault)


def get_authorization(
    settings: Settings = Depends(get_settings),
    connections: EmailConnections = Depends(get_connections),
) -> EmailAuthorization:
    """Construct the session-bound OAuth flow service."""
    return EmailAuthorization(settings, connections)


Principal = Annotated[AuthenticatedUser, Depends(get_authenticated_user)]
Database = Annotated[AsyncSession, Depends(get_db)]
Connections = Annotated[EmailConnections, Depends(get_connections)]
Authorization = Annotated[EmailAuthorization, Depends(get_authorization)]


@router.post(
    "/authorize", dependencies=[Depends(rate_limit("gmail_authorize", 10, 60))],
    responses={401: _ERROR, 409: _ERROR, 429: _ERROR, 503: _ERROR},
)
async def authorize(
    payload: AuthorizationRequest, response: Response, principal: Principal,
    db: Database, authorization: Authorization,
) -> AuthorizationResponse:
    """Start Gmail authorization for the signed-in app session."""
    response.headers.update(_PRIVATE_HEADERS)
    return await authorization.begin(db, principal.user.id, principal.session_id, payload.platform)


@router.get(
    "/callback", response_class=RedirectResponse, status_code=303,
    dependencies=[Depends(rate_limit("gmail_callback", 120, 60))],
    responses={400: _ERROR, 429: _ERROR, 503: _ERROR},
)
async def oauth_callback(
    db: Database, authorization: Authorization,
    state: str | None = None, code: str | None = None, error: str | None = None,
) -> RedirectResponse:
    """Consume Google's state and redirect to the fixed client return target."""
    location = await authorization.callback(db, state or "", code, error)
    return RedirectResponse(location, status_code=303, headers=_PRIVATE_HEADERS)


@router.post(
    "/complete", dependencies=[Depends(rate_limit("gmail_complete", 10, 60))],
    responses={400: _ERROR, 401: _ERROR, 404: _ERROR, 409: _ERROR, 429: _ERROR, 503: _ERROR},
)
async def complete_authorization(
    payload: CompletionRequest, response: Response, principal: Principal,
    db: Database, authorization: Authorization,
) -> ConnectionStatus:
    """Exchange the code on the server and link the Gmail account."""
    response.headers.update(_PRIVATE_HEADERS)
    return await authorization.complete(
        db, principal.user.id, principal.session_id, payload.flow_id, payload.result.get_secret_value(),
    )


@router.get("/status", responses={401: _ERROR, 503: _ERROR})
async def connection_status(
    response: Response, principal: Principal, db: Database, connections: Connections,
) -> ConnectionStatus:
    """Read the caller's Gmail connection state."""
    response.headers.update(_PRIVATE_HEADERS)
    return await connections.status(db, principal.user.id)


@router.delete(
    "/disconnect", status_code=204, response_model=None,
    dependencies=[Depends(rate_limit("gmail_disconnect", 10, 60))],
    responses={202: {"model": ConnectionStatus}, 401: _ERROR, 429: _ERROR, 503: _ERROR},
)
async def disconnect(
    response: Response, principal: Principal, db: Database, connections: Connections,
) -> ConnectionStatus | Response:
    """Suspend local use and attempt to revoke the Google credential."""
    if await connections.disconnect(db, principal.user.id):
        return Response(status_code=204, headers=_PRIVATE_HEADERS)
    response.status_code = 202
    response.headers.update(_PRIVATE_HEADERS)
    return ConnectionStatus(status="revocation_pending", scopes=connections.provider.scopes)


@router.post(
    "/sync", status_code=501, response_model=AuthErrorResponse,
    dependencies=[Depends(rate_limit("gmail_sync", 20, 60))],
    responses={401: _ERROR, 409: _ERROR, 429: _ERROR, 503: _ERROR},
)
async def request_sync(principal: Principal, db: Database, connections: Connections) -> None:
    """Validate provider authorization and report the deferred Phase 7 import."""
    await connections.refresh_if_needed(db, principal.user.id)
    raise AppException("Gmail synchronization is scheduled for Phase 7.", "GMAIL_SYNC_NOT_IMPLEMENTED", 501)
