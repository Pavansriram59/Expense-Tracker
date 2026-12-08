"""Pydantic schemas for user registration, responses, and profile updates."""

import uuid
from datetime import datetime
from typing import Annotated, Optional

from pydantic import AfterValidator, BaseModel, ConfigDict, EmailStr, Field, SecretStr, field_validator


def normalize_email(email: str) -> str:
    """Normalize an already validated address for account lookup and storage."""
    email = email.strip().lower()
    if len(email) > 255:
        raise ValueError("Email address must contain at most 255 characters")
    return email


NormalizedEmail = Annotated[EmailStr, AfterValidator(normalize_email)]


class UserRegisterRequest(BaseModel):
    """Payload for registering a new user."""

    email: NormalizedEmail = Field(description="Unique email address for authentication")
    password: SecretStr = Field(
        min_length=8, max_length=128, description="Account password (8 to 128 characters)",
    )
    full_name: str = Field(min_length=1, max_length=150, description="User full display name")
    base_currency: str = Field(
        default="INR", min_length=3, max_length=3, description="Three-letter currency code",
    )

    @field_validator("base_currency", mode="before")
    @classmethod
    def validate_currency(cls, value: object) -> object:
        """Trim and uppercase ASCII currency codes."""
        if not isinstance(value, str):
            return value
        code = value.strip()
        if not code.isascii() or not code.isalpha():
            raise ValueError("base_currency must contain three ASCII letters")
        return code.upper()

    @field_validator("full_name", mode="before")
    @classmethod
    def validate_full_name(cls, value: object) -> object:
        """Trim display names and reject NUL characters before storage."""
        if not isinstance(value, str):
            return value
        if "\x00" in value:
            raise ValueError("full_name cannot contain a null character")
        return value.strip()


class UserUpdateRequest(BaseModel):
    """Payload for updating user profile fields."""

    full_name: Optional[str] = Field(default=None, min_length=1, max_length=150, description="Updated display name")
    base_currency: Optional[str] = Field(default=None, min_length=3, max_length=3, description="Updated ISO-4217 Currency Code")

    @field_validator("base_currency")
    @classmethod
    def validate_currency(cls, v: Optional[str]) -> Optional[str]:
        if v is None:
            return None
        code = v.strip().upper()
        if len(code) != 3 or not code.isalpha():
            raise ValueError("base_currency must be a 3-letter ISO-4217 currency code")
        return code

    @field_validator("full_name")
    @classmethod
    def validate_full_name(cls, v: Optional[str]) -> Optional[str]:
        if v is None:
            return None
        name = v.strip()
        if not name:
            raise ValueError("full_name cannot be blank")
        return name


class UserResponse(BaseModel):
    """Public user profile response representation."""

    id: uuid.UUID
    email: EmailStr
    full_name: str
    base_currency: str
    is_active: bool
    is_verified: bool
    created_at: datetime
    updated_at: datetime

    model_config = ConfigDict(from_attributes=True)
