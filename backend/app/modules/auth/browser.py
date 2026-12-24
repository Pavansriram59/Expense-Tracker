"""Same-origin browser session adapter for the existing bearer token lifecycle."""

from typing import Annotated
from urllib.parse import urlsplit

from fastapi import APIRouter, Depends, Request, Response
from pydantic import BaseModel
from sqlalchemy.ext.asyncio import AsyncSession

from app.api.deps import AuthenticatedUser, get_authenticated_user
from app.core.config import Settings, get_settings
from app.core.exceptions import ForbiddenException, UnauthorizedException
from app.db.session import get_db
from app.modules.auth.rate_limit import rate_limit
from app.modules.auth.schemas import LoginRequest, TokenResponse
from app.modules.auth.service import AuthService
from app.modules.auth.sessions import revoke_session, rotate_refresh_token

COOKIE = "__Host-canopy-refresh"
Database = Annotated[AsyncSession, Depends(get_db)]
Owner = Annotated[AuthenticatedUser, Depends(get_authenticated_user)]


def require_origin(request: Request, settings: Annotated[Settings, Depends(get_settings)]) -> None:
    """Reject cross-origin calls and simple form submissions before reading cookies."""
    # A separately hosted frontend proxies the same-origin browser request to Render.
    # Use a configured origin in that case, never a client-supplied forwarded host.
    raw_origin = request.headers.get("origin", "")
    if settings.BROWSER_SESSION_ORIGIN:
        if raw_origin != settings.BROWSER_SESSION_ORIGIN or request.headers.get("x-canopy-session") != "1":
            raise ForbiddenException("Browser session requests must be same-origin.")
        return
    try:
        origin = urlsplit(raw_origin)
    except ValueError as error:
        raise ForbiddenException("Browser session requests must be same-origin.") from error
    loopback = settings.ENVIRONMENT == "development" and origin.hostname in {"localhost", "127.0.0.1", "::1"}
    if (
        origin.netloc != request.url.netloc
        or origin.username is not None
        or origin.path or origin.query or origin.fragment
        or not (origin.scheme == "https" or (loopback and origin.scheme == "http"))
        or request.headers.get("x-canopy-session") != "1"
    ):
        raise ForbiddenException("Browser session requests must be same-origin.")


router = APIRouter(prefix="/browser", dependencies=[Depends(require_origin)])


class BrowserAccess(BaseModel):
    """Access credentials only; the refresh credential never appears in JSON."""

    access_token: str
    token_type: str
    expires_in: int


def _issue(response: Response, tokens: TokenResponse) -> BrowserAccess:
    response.set_cookie(COOKIE, tokens.refresh_token, secure=True, httponly=True, samesite="strict")
    response.headers["Cache-Control"] = "no-store"
    return BrowserAccess(
        access_token=tokens.access_token, token_type=tokens.token_type, expires_in=tokens.expires_in,
    )


@router.post("/login", dependencies=[Depends(rate_limit("login", 12, 60))])
async def login(payload: LoginRequest, response: Response, db: Database) -> BrowserAccess:
    """Start a browser session using the same login policy as the native endpoint."""
    tokens = await AuthService().authenticate(db, payload.email, payload.password.get_secret_value())
    return _issue(response, tokens)


@router.post("/refresh", dependencies=[Depends(rate_limit("refresh", 60, 60))])
async def refresh(request: Request, response: Response, db: Database) -> BrowserAccess:
    """Rotate the protected refresh cookie using the existing replay protection."""
    token = request.cookies.get(COOKIE)
    if not token or len(token) > 2048:
        raise UnauthorizedException("No active browser session.", code="NO_BROWSER_SESSION")
    return _issue(response, await rotate_refresh_token(db, token))


@router.post("/logout", status_code=204, dependencies=[Depends(rate_limit("logout", 30, 60))])
async def logout(response: Response, db: Database, owner: Owner) -> None:
    """Revoke the access token's family and expire the refresh cookie."""
    await revoke_session(db, owner.user.id, owner.session_id, None)
    response.delete_cookie(COOKIE, secure=True, httponly=True, samesite="strict")
    response.headers["Cache-Control"] = "no-store"
