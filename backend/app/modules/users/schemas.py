"""Pydantic schemas for user registration, responses, and profile updates."""

import uuid
from datetime import datetime
from typing import Annotated

from pydantic import (
    AfterValidator, BaseModel, BeforeValidator, ConfigDict, EmailStr, Field, SecretStr, field_validator,
)


def normalize_email(email: str) -> str:
    """Normalize an already validated address for account lookup and storage."""
    email = email.strip().lower()
    if len(email) > 255:
        raise ValueError("Email address must contain at most 255 characters")
    return email


NormalizedEmail = Annotated[EmailStr, AfterValidator(normalize_email)]


def _clean_currency(value: object) -> object:
    if not isinstance(value, str):
        return value
    code = value.strip()
    if not code.isascii() or not code.isalpha():
        raise ValueError("base_currency must contain three ASCII letters")
    return code.upper()


def _clean_name(value: object) -> object:
    if not isinstance(value, str):
        return value
    if "\x00" in value:
        raise ValueError("full_name cannot contain a null character")
    return value.strip()


DisplayName = Annotated[str, Field(min_length=1, max_length=150), BeforeValidator(_clean_name)]
CurrencyCode = Annotated[str, Field(min_length=3, max_length=3), BeforeValidator(_clean_currency)]


class UserRegisterRequest(BaseModel):
    """Payload for registering a new user."""

    email: NormalizedEmail = Field(description="Unique email address for authentication")
    password: SecretStr = Field(
        min_length=8, max_length=128, description="Account password (8 to 128 characters)",
    )
    full_name: DisplayName = Field(description="User full display name")
    base_currency: CurrencyCode = Field(default="INR", description="Three-letter currency code")


class UserUpdateRequest(BaseModel):
    """Payload for updating user profile fields."""

    model_config = ConfigDict(extra="forbid")

    full_name: DisplayName | None = Field(default=None, description="Updated display name")
    base_currency: CurrencyCode | None = Field(default=None, description="Updated currency code")

    @field_validator("full_name", "base_currency", mode="before", json_schema_input_type=str)
    @classmethod
    def reject_null(cls, value: object) -> object:
        """Omit unchanged fields and reject explicit nulls."""
        if value is None:
            raise ValueError("Field cannot be null")
        return value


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
