"""Centralized application settings driven by environment variables."""

import json
from functools import lru_cache
from typing import Any, List, Literal, Union
from urllib.parse import urlsplit

from pydantic import Field, SecretStr, computed_field, field_validator, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict
from sqlalchemy import URL

from app.core.encryption.key_name import valid_key_name


class Settings(BaseSettings):
    """Application configuration settings."""

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        case_sensitive=False,
        extra="ignore",
        hide_input_in_errors=True,
    )

    # General
    PROJECT_NAME: str = "Personal Finance Tracker"
    VERSION: str = "1.0.0"
    API_V1_STR: str = "/api/v1"
    ENVIRONMENT: str = Field(default="development", description="development | staging | production | test")
    DEBUG: bool = Field(default=False, description="Debug mode flag")

    # Security
    SECRET_KEY: str = Field(
        description="JWT signing key supplied by the environment",
        repr=False,
    )
    ACCESS_TOKEN_EXPIRE_MINUTES: int = Field(
        default=15, ge=1, le=15, description="Access token lifetime in minutes",
    )
    REFRESH_TOKEN_EXPIRE_DAYS: int = Field(
        default=7, ge=1, le=7, description="Absolute login session lifetime in days",
    )

    GMAIL_OAUTH_ENABLED: bool = False
    GMAIL_IMPORT_ENABLED: bool = False
    GMAIL_BACKGROUND_ENABLED: bool = False
    RECONCILIATION_HIGH_SECONDS: int = Field(default=300, gt=0, le=86400)
    RECONCILIATION_REVIEW_SECONDS: int = Field(default=1800, gt=0, le=86400)
    GOOGLE_OAUTH_CLIENT_ID: str = ""
    GOOGLE_OAUTH_CLIENT_SECRET: SecretStr = SecretStr("")
    GOOGLE_OAUTH_REDIRECT_URI: str = ""
    GMAIL_ANGULAR_RETURN_URL: str = ""
    GMAIL_ANDROID_RETURN_URL: str = ""
    ENCRYPTION_PROVIDER: Literal["google_cloud_kms"] = "google_cloud_kms"
    GCP_KMS_KEY_NAME: str = ""

    # PostgreSQL Database
    POSTGRES_SERVER: str = Field(default="localhost", description="PostgreSQL host")
    POSTGRES_PORT: int = Field(default=5432, description="PostgreSQL port")
    POSTGRES_USER: str = Field(default="postgres", description="PostgreSQL user")
    POSTGRES_PASSWORD: str = Field(default="postgres_password", description="PostgreSQL password", repr=False)
    POSTGRES_DB: str = Field(default="financetracker", description="PostgreSQL database name")
    DATABASE_URL: str | None = Field(
        default=None,
        description="Async database connection string. If omitted, built from POSTGRES_* settings.",
        repr=False,
    )

    # Database Pool Settings
    DB_POOL_SIZE: int = Field(default=5, description="Queue pool size")
    DB_MAX_OVERFLOW: int = Field(default=10, description="Max overflow connections")
    DB_POOL_TIMEOUT: int = Field(default=30, description="Pool connection timeout in seconds")

    # CORS Allowed Origins
    CORS_ORIGINS: Union[List[str], str] = Field(
        default_factory=lambda: [
            "http://localhost:3000",
            "http://localhost:4200",
            "http://localhost:8000",
        ],
        description="Allowed CORS origin domains (list or comma-separated string)",
    )

    # Structured Logging
    LOG_LEVEL: str = Field(default="INFO", description="Logging level: DEBUG, INFO, WARNING, ERROR, CRITICAL")
    LOG_FORMAT: str = Field(default="json", description="Log output format: json | text")

    @model_validator(mode="after")
    def validate_gmail_settings(self) -> "Settings":
        """Require a configured web client, trusted targets, and Cloud KMS when enabled."""
        if self.GCP_KMS_KEY_NAME and not valid_key_name(self.GCP_KMS_KEY_NAME):
            raise ValueError("GCP_KMS_KEY_NAME must be a fully qualified Cloud KMS CryptoKey")
        if not self.GMAIL_OAUTH_ENABLED:
            return self
        if not self.GOOGLE_OAUTH_CLIENT_ID or not self.GOOGLE_OAUTH_CLIENT_SECRET.get_secret_value():
            raise ValueError("Gmail integration requires Google OAuth client credentials")
        targets = {
            "GOOGLE_OAUTH_REDIRECT_URI": self.GOOGLE_OAUTH_REDIRECT_URI,
            "GMAIL_ANGULAR_RETURN_URL": self.GMAIL_ANGULAR_RETURN_URL,
            "GMAIL_ANDROID_RETURN_URL": self.GMAIL_ANDROID_RETURN_URL,
        }
        for name, value in targets.items():
            target = urlsplit(value)
            if (target.scheme != "https" or not target.hostname or target.username is not None
                    or target.query or target.fragment or any(c.isspace() for c in value)
                    or "?" in value or "#" in value or "\\" in value):
                raise ValueError(f"{name} must be an absolute HTTPS URL without credentials or query")
        if not self.GCP_KMS_KEY_NAME:
            raise ValueError("GCP_KMS_KEY_NAME is required when Gmail authorization is enabled")
        return self

    @field_validator("SECRET_KEY")
    @classmethod
    def validate_signing_key(cls, value: str) -> str:
        """Require at least 256 bits of key material for HS256."""
        if len(value.encode("utf-8")) < 32 or not value.strip():
            raise ValueError("SECRET_KEY must contain at least 32 bytes")
        return value

    @field_validator("CORS_ORIGINS", mode="after")
    @classmethod
    def assemble_cors_origins(cls, v: Union[List[str], str]) -> List[str]:
        """Convert comma-separated string or json string into a list of strings."""
        if isinstance(v, str):
            if v.startswith("[") and v.endswith("]"):
                try:
                    parsed = json.loads(v)
                    if isinstance(parsed, list):
                        return [str(item).strip() for item in parsed if str(item).strip()]
                except json.JSONDecodeError:
                    pass
            return [origin.strip() for origin in v.split(",") if origin.strip()]
        if isinstance(v, list):
            return [str(origin).strip() for origin in v if str(origin).strip()]
        return []

    @computed_field(repr=False)  # type: ignore[prop-decorator]
    @property
    def async_database_url(self) -> str:
        """Return the async database URL, generating from parts if not explicitly provided."""
        if self.DATABASE_URL:
            return self.DATABASE_URL
        return URL.create(
            "postgresql+asyncpg",
            username=self.POSTGRES_USER,
            password=self.POSTGRES_PASSWORD,
            host=self.POSTGRES_SERVER,
            port=self.POSTGRES_PORT,
            database=self.POSTGRES_DB,
        ).render_as_string(hide_password=False)

    @computed_field(repr=False)  # type: ignore[prop-decorator]
    @property
    def sync_database_url(self) -> str:
        """Return a sync driver URL (for Alembic or tools requiring sync drivers)."""
        url = self.async_database_url
        if "+asyncpg" in url:
            return url.replace("+asyncpg", "")
        if "+aiosqlite" in url:
            return url.replace("+aiosqlite", "")
        return url


def parse_cors_origins(v: Any) -> List[str]:
    """Helper function to parse origins for tests or standalone usage."""
    return Settings.assemble_cors_origins(v)


@lru_cache
def get_settings() -> Settings:
    """Cached singleton instance of application settings."""
    return Settings()
