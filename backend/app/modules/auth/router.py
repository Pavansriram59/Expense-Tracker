"""Authentication module router exposing registration, login, refresh, and logout."""

from typing import Any, Dict, Optional

from fastapi import APIRouter, Depends, Response, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.api.deps import AuthenticatedUser, get_authenticated_user
from app.db.session import get_db
from app.modules.auth.rate_limit import rate_limit
from app.modules.auth.schemas import (
    AuthErrorResponse,
    LoginRequest,
    LogoutRequest,
    RefreshTokenRequest,
    TokenResponse,
)
from app.modules.auth.service import AuthService
from app.modules.auth.sessions import revoke_session, rotate_refresh_token
from app.modules.users.models import User
from app.modules.users.schemas import UserRegisterRequest, UserResponse

router = APIRouter()
auth_service = AuthService()
RATE_LIMIT_RESPONSE = {
    "model": AuthErrorResponse,
    "description": "Authentication rate limit exceeded",
    "headers": {"Retry-After": {"schema": {"type": "integer"}}},
}


@router.post(
    "/register",
    status_code=status.HTTP_201_CREATED,
    response_model=UserResponse,
    summary="Register New User",
    dependencies=[Depends(rate_limit("register", 10, 600))],
    response_description="Created account metadata",
    responses={
        409: {"model": AuthErrorResponse, "description": "Email already registered"},
        422: {"model": AuthErrorResponse, "description": "Invalid registration payload"},
        429: RATE_LIMIT_RESPONSE,
    },
)
async def register_user(
    payload: UserRegisterRequest,
    db: AsyncSession = Depends(get_db),
) -> User:
    """Register a new user account with email, password, and name."""
    return await auth_service.register(db, payload)


@router.post(
    "/login",
    status_code=status.HTTP_200_OK,
    response_model=TokenResponse,
    summary="Authenticate & Login",
    dependencies=[Depends(rate_limit("login", 12, 60))],
    response_description="Access token and rotating refresh token",
    responses={
        401: {"model": AuthErrorResponse, "description": "Invalid email or password"},
        403: {"model": AuthErrorResponse, "description": "Account deactivated"},
        422: {"model": AuthErrorResponse, "description": "Invalid login payload"},
        429: RATE_LIMIT_RESPONSE,
    },
)
async def login(
    payload: LoginRequest,
    response: Response,
    db: AsyncSession = Depends(get_db),
) -> TokenResponse:
    """Authenticate with credentials to obtain a JWT access token and refresh token."""
    tokens = await auth_service.authenticate(db, payload.email, payload.password.get_secret_value())
    response.headers["Cache-Control"] = "no-store"
    return tokens


@router.post(
    "/refresh",
    status_code=status.HTTP_200_OK,
    response_model=TokenResponse,
    summary="Rotate Refresh Token",
    dependencies=[Depends(rate_limit("refresh", 60, 60))],
    response_description="New access token and rotated refresh token",
    responses={
        401: {"model": AuthErrorResponse, "description": "Refresh token or session is inactive"},
        422: {"model": AuthErrorResponse, "description": "Invalid refresh payload"},
        429: RATE_LIMIT_RESPONSE,
    },
)
async def refresh_token(
    payload: RefreshTokenRequest,
    response: Response,
    db: AsyncSession = Depends(get_db),
) -> TokenResponse:
    """Exchange an active refresh token for a new token pair with family rotation."""
    tokens = await rotate_refresh_token(db, payload.refresh_token.get_secret_value())
    response.headers["Cache-Control"] = "no-store"
    return tokens


@router.post(
    "/logout",
    status_code=status.HTTP_204_NO_CONTENT,
    summary="Revoke Current Session",
    dependencies=[Depends(rate_limit("logout", 30, 60))],
    response_description="Session invalidated",
    responses={
        401: {"model": AuthErrorResponse, "description": "Authentication required"},
        404: {"model": AuthErrorResponse, "description": "Refresh token is outside this session"},
        422: {"model": AuthErrorResponse, "description": "Invalid logout payload"},
        429: RATE_LIMIT_RESPONSE,
    },
)
async def logout(
    payload: Optional[LogoutRequest] = None,
    authenticated: AuthenticatedUser = Depends(get_authenticated_user),
    db: AsyncSession = Depends(get_db),
) -> None:
    """Revoke active refresh tokens for the authenticated user session."""
    raw_token = payload.refresh_token.get_secret_value() if payload and payload.refresh_token else None
    await revoke_session(db, authenticated.user.id, authenticated.session_id, raw_token)


@router.get(
    "/status",
    status_code=status.HTTP_200_OK,
    summary="Auth Module Status",
)
async def get_auth_status() -> Dict[str, Any]:
    """Status endpoint verifying auth module availability."""
    return {"module": "auth", "status": "active", "ready": True}
