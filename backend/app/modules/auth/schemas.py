"""Pydantic schemas for authentication requests and responses."""

from typing import Optional

from pydantic import BaseModel, Field, SecretStr

from app.modules.users.schemas import NormalizedEmail


class LoginRequest(BaseModel):
    """User credentials for authentication."""

    email: NormalizedEmail = Field(description="User account email")
    password: SecretStr = Field(min_length=1, max_length=128, description="Account password")


class AuthErrorField(BaseModel):
    """Description of one invalid request field."""

    field: str
    message: str
    type: str


class AuthErrorResponse(BaseModel):
    """Standard API error response for authentication operations."""

    code: str
    detail: str
    errors: list[AuthErrorField]
    request_id: str


class RefreshTokenRequest(BaseModel):
    """Payload to exchange a refresh token for a new token pair."""

    refresh_token: SecretStr = Field(min_length=1, max_length=2048, description="Current refresh token")


class LogoutRequest(BaseModel):
    """Optional payload when logging out to specify which refresh token family to revoke."""

    refresh_token: Optional[SecretStr] = Field(
        default=None, min_length=1, max_length=2048, description="Refresh token for this session",
    )


class TokenResponse(BaseModel):
    """Access and refresh token response matching docs/API_CONTRACT.md."""

    access_token: str = Field(description="Short-lived JWT access token", repr=False)
    refresh_token: str = Field(description="Rotating JWT refresh token", repr=False)
    token_type: str = Field(default="bearer", description="Token scheme type")
    expires_in: int = Field(description="Access token lifespan in seconds")
