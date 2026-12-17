"""HTTP entry points for Gmail connection management."""

from collections.abc import AsyncIterator
from typing import Annotated
from uuid import UUID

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
from app.modules.ingestion.gmail_api import GmailApi
from app.modules.ingestion.gmail_batches import GmailImportRequest, GmailImportStatus
from app.modules.ingestion.gmail_import import GmailImports

from .flows import EmailAuthorization
from .providers import GoogleOAuthProvider
from .schemas import AuthorizationRequest, AuthorizationResponse, CompletionRequest, ConnectionStatus, ConnectionSyncStatus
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


def require_import_enabled(settings: Settings = Depends(get_settings)) -> None:
    """Keep restricted-scope Gmail reads off until explicitly released."""
    if not settings.GMAIL_IMPORT_ENABLED:
        raise AppException("Gmail message import is disabled.", "GMAIL_IMPORT_DISABLED", 503)


def get_imports(
    connections: EmailConnections = Depends(get_connections),
    provider: GoogleOAuthProvider = Depends(get_email_provider),
) -> GmailImports:
    """Reuse the existing secure provider HTTP transport for mailbox reads."""
    return GmailImports(connections, GmailApi(provider.http))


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
) -> ConnectionSyncStatus:
    """Read the caller's Gmail connection state."""
    response.headers.update(_PRIVATE_HEADERS)
    return await connections.sync_status(db, principal.user.id)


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
    "/sync", dependencies=[Depends(require_import_enabled), Depends(rate_limit("gmail_sync", 20, 60))],
    responses={401: _ERROR, 409: _ERROR, 429: _ERROR, 503: _ERROR},
)
async def request_sync(
    response: Response, principal: Principal, db: Database,
    imports: Annotated[GmailImports, Depends(get_imports)],
    payload: GmailImportRequest | None = None,
) -> GmailImportStatus:
    """Start or advance one bounded slice and return its owner-private progress."""
    response.headers.update(_PRIVATE_HEADERS)
    return await imports.advance(db, principal.user.id, payload)


@router.get("/sync/{batch_id}", responses={401: _ERROR, 404: _ERROR})
async def import_status(
    batch_id: UUID, response: Response, principal: Principal, db: Database,
) -> GmailImportStatus:
    """Read saved progress without opening credentials or contacting Gmail."""
    response.headers.update(_PRIVATE_HEADERS)
    return await GmailImports.status(db, principal.user.id, batch_id)


@router.get("/sync", responses={401: _ERROR})
async def import_history(
    response: Response, principal: Principal, db: Database,
) -> list[GmailImportStatus]:
    """Return recent owner-private import status and result summaries."""
    response.headers.update(_PRIVATE_HEADERS)
    return await GmailImports.recent(db, principal.user.id)
