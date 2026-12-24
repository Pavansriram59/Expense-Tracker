"""Centralized application settings driven by environment variables."""

import json
from functools import lru_cache
from typing import Any, List, Literal, Union
from urllib.parse import urlsplit

from pydantic import Field, SecretStr, ValidationError, computed_field, field_validator, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict
from sqlalchemy.engine import URL

from app.core.encryption.aes_gcm import parse_keyring
from app.core.encryption.key_name import valid_key_name
from app.db.connection import async_url, postgres_connection


def _configuration_error(message: str) -> ValidationError:
    """Suppress model-level input dictionaries that can include secrets."""
    return ValidationError.from_exception_data("Settings", [{
        "type": "value_error", "loc": (), "input": "[redacted]", "ctx": {"error": ValueError(message)},
    }], hide_input=True)


class DatabaseSettings(BaseSettings):
    """Connection settings shared by the API and standalone Alembic commands."""

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        case_sensitive=False,
        extra="ignore",
        hide_input_in_errors=True,
    )

    ENVIRONMENT: Literal["development", "staging", "production", "test"] = "development"
    POSTGRES_SERVER: str = "localhost"
    POSTGRES_PORT: int = 5432
    POSTGRES_USER: str = "postgres"
    POSTGRES_PASSWORD: str = Field(default="postgres_password", repr=False)
    POSTGRES_DB: str = "financetracker"
    DATABASE_URL: str | None = Field(default=None, repr=False)
    MIGRATION_DATABASE_URL: str | None = Field(default=None, repr=False)
    DB_PROVIDER: Literal["local", "neon", "supabase"] | None = None
    NEON_DATABASE_URL: str | None = Field(default=None, repr=False)
    NEON_MIGRATION_DATABASE_URL: str | None = Field(default=None, repr=False)
    SUPABASE_DATABASE_URL: str | None = Field(default=None, repr=False)
    SUPABASE_MIGRATION_DATABASE_URL: str | None = Field(default=None, repr=False)
    DB_CONNECT_TIMEOUT: int = Field(default=10, ge=1, le=60)

    @field_validator("ENVIRONMENT", mode="before")
    @classmethod
    def normalize_environment(cls, value: object) -> object:
        """Keep environment names case-insensitive while catching typos."""
        return value.casefold() if isinstance(value, str) else value

    @computed_field(repr=False)  # type: ignore[prop-decorator]
    @property
    def async_database_url(self) -> str:
        """Return the explicit application URL or the local Compose-compatible fallback."""
        url, _ = self._selected_database(migration=False)
        return url.render_as_string(hide_password=False)

    def _local_database(self) -> URL:
        return URL.create(
            "postgresql+asyncpg",
            username=self.POSTGRES_USER,
            password=self.POSTGRES_PASSWORD,
            host=self.POSTGRES_SERVER,
            port=self.POSTGRES_PORT,
            database=self.POSTGRES_DB,
        )

    def _selected_database(self, *, migration: bool) -> tuple[URL, str | None]:
        production = self.ENVIRONMENT == "production"
        provider = self.DB_PROVIDER or ("neon" if production else "local")
        name = "MIGRATION_DATABASE_URL" if migration else "DATABASE_URL"
        if production and provider == "local":
            raise ValueError("DB_PROVIDER=local is not supported in production")
        legacy = getattr(self, name)
        if provider == "local":
            return (async_url(legacy or self.DATABASE_URL) if legacy or self.DATABASE_URL
                    else self._local_database()), None

        setting = f"{provider.upper()}_{name}"
        named = getattr(self, setting)
        # Only Neon can use the legacy settings; Supabase is always opted in explicitly.
        value = named or (legacy if provider == "neon" else None)
        if not value:
            raise ValueError(f"{setting} is required for DB_PROVIDER={provider}")
        try:
            url = async_url(value)
        except ValueError:
            raise ValueError(f"{setting} must be a valid PostgreSQL URL") from None
        # Preserve Phase 11 generic URLs for installations that have not opted in.
        return url, provider if named or self.DB_PROVIDER else None

    @computed_field(repr=False)  # type: ignore[prop-decorator]
    @property
    def sync_database_url(self) -> str:
        """Return the driver-neutral sync URL for compatibility with existing tools."""
        url = async_url(self.async_database_url)
        return url.set(drivername=url.get_backend_name()).render_as_string(hide_password=False)

    def database_connection(self, *, migration: bool = False) -> tuple[URL, dict[str, Any]]:
        """Resolve the target and asyncpg options without connecting to PostgreSQL."""
        url, provider = self._selected_database(migration=migration)
        production = self.ENVIRONMENT == "production"
        if not production and not provider and url.drivername == "sqlite+aiosqlite":
            return url, {"check_same_thread": False}
        if url.drivername != "postgresql+asyncpg":
            raise ValueError("A PostgreSQL connection URL using asyncpg is required")
        return postgres_connection(
            url, production=production, migration=migration, timeout=self.DB_CONNECT_TIMEOUT,
            provider=provider,
        )


class Settings(DatabaseSettings):
    """Application configuration settings."""

    # General
    PROJECT_NAME: str = "Personal Finance Tracker"
    VERSION: str = "1.0.0"
    API_V1_STR: str = "/api/v1"
    DEBUG: bool = Field(default=False, description="Debug mode flag")
    FORWARDED_ALLOW_IPS: str = "127.0.0.1"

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
    ENCRYPTION_PROVIDER: Literal["aes_gcm", "google_cloud_kms"] = "aes_gcm"
    GCP_KMS_KEY_NAME: str = ""
    AES_GCM_ACTIVE_KEY_ID: str = ""
    AES_GCM_KEYS_JSON: SecretStr = Field(default=SecretStr(""), repr=False)

    # Database Pool Settings
    DB_POOL_SIZE: int = Field(default=5, ge=1, description="Queue pool size")
    DB_MAX_OVERFLOW: int = Field(default=10, ge=0, description="Max overflow connections")
    DB_POOL_TIMEOUT: int = Field(default=30, ge=1, description="Pool connection timeout in seconds")
    BROWSER_SESSION_ORIGIN: str = ""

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

    @field_validator("AES_GCM_KEYS_JSON", mode="before")
    @classmethod
    def validate_aes_keyring_input(cls, value: object) -> object:
        """Ensure a malformed input type cannot leak key material in validation errors."""
        if not isinstance(value, (str, SecretStr)):
            raise _configuration_error("AES_GCM_KEYS_JSON must be a JSON string")
        return value

    @model_validator(mode="after")
    def validate_gmail_settings(self) -> "Settings":
        """Require trusted OAuth configuration and the selected encryption provider."""
        if (self.ENCRYPTION_PROVIDER == "google_cloud_kms"
                and self.GCP_KMS_KEY_NAME and not valid_key_name(self.GCP_KMS_KEY_NAME)):
            raise _configuration_error("GCP_KMS_KEY_NAME must be a fully qualified Cloud KMS CryptoKey")
        if not self.GMAIL_OAUTH_ENABLED:
            return self
        if not self.GOOGLE_OAUTH_CLIENT_ID or not self.GOOGLE_OAUTH_CLIENT_SECRET.get_secret_value():
            raise _configuration_error("Gmail integration requires Google OAuth client credentials")
        targets = {
            "GOOGLE_OAUTH_REDIRECT_URI": self.GOOGLE_OAUTH_REDIRECT_URI,
            "GMAIL_ANGULAR_RETURN_URL": self.GMAIL_ANGULAR_RETURN_URL,
            "GMAIL_ANDROID_RETURN_URL": self.GMAIL_ANDROID_RETURN_URL,
        }
        for name, value in targets.items():
            try:
                target = urlsplit(value)
                hostname = target.hostname
                port = target.port
            except ValueError:
                raise _configuration_error(f"{name} must be a valid HTTPS URL") from None
            if (target.scheme != "https" or not hostname or target.username is not None
                    or target.query or target.fragment or any(c.isspace() for c in value)
                    or port == 0 or target.netloc.endswith(":")
                    or "?" in value or "#" in value or "\\" in value):
                raise _configuration_error(f"{name} must be an absolute HTTPS URL without credentials or query")
        if self.ENVIRONMENT == "production":
            self._validate_gmail_return_paths()
        if self.ENCRYPTION_PROVIDER == "aes_gcm":
            try:
                parse_keyring(self.AES_GCM_ACTIVE_KEY_ID, self.AES_GCM_KEYS_JSON.get_secret_value())
            except ValueError as exc:
                raise _configuration_error(str(exc)) from None
        elif not self.GCP_KMS_KEY_NAME:
            raise _configuration_error("GCP_KMS_KEY_NAME is required when Gmail authorization is enabled")
        return self

    def _validate_gmail_return_paths(self) -> None:
        callback = "/email-connections/gmail/callback"
        if urlsplit(self.GOOGLE_OAUTH_REDIRECT_URI).path not in {
            f"{self.API_V1_STR}{callback}", f"/v1{callback}",
        }:
            raise _configuration_error("GOOGLE_OAUTH_REDIRECT_URI must point to the Gmail callback route")
        angular = urlsplit(self.GMAIL_ANGULAR_RETURN_URL)
        if (angular.path != "/settings/gmail" or (
            self.BROWSER_SESSION_ORIGIN and f"{angular.scheme}://{angular.netloc}" != self.BROWSER_SESSION_ORIGIN
        )):
            raise _configuration_error("GMAIL_ANGULAR_RETURN_URL must use the frontend's /settings/gmail route")
        android = urlsplit(self.GMAIL_ANDROID_RETURN_URL)
        if android.path != "/gmail" or android.netloc != android.hostname:
            raise _configuration_error("GMAIL_ANDROID_RETURN_URL must use the Android App Link host and /gmail")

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

    @model_validator(mode="after")
    def validate_cors_origins(self) -> "Settings":
        """Limit credentialed CORS to explicit origins, with no production default."""
        production = self.ENVIRONMENT.casefold() == "production"
        if production and "CORS_ORIGINS" not in self.model_fields_set:
            self.CORS_ORIGINS = []
        schemes = {"https"} if production else {"http", "https"}
        for origin in self.CORS_ORIGINS:
            if not _valid_origin(origin, schemes):
                raise _configuration_error("CORS_ORIGINS must list exact origins (HTTPS in production)")
        return self

    @model_validator(mode="after")
    def validate_deployment(self) -> "Settings":
        """Fail closed on unsafe production configuration before serving requests."""
        if self.BROWSER_SESSION_ORIGIN and not _valid_origin(self.BROWSER_SESSION_ORIGIN, {"https"}):
            raise _configuration_error("BROWSER_SESSION_ORIGIN must be one exact HTTPS origin")
        if self.ENVIRONMENT != "production":
            return self
        if self.DEBUG:
            raise _configuration_error("DEBUG must be false in production")
        if "*" in self.FORWARDED_ALLOW_IPS:
            raise _configuration_error("FORWARDED_ALLOW_IPS cannot trust all peers in production")
        try:
            self.database_connection()
        except ValueError as error:
            raise _configuration_error(str(error)) from None
        if "DB_POOL_SIZE" not in self.model_fields_set:
            self.DB_POOL_SIZE = 2
        if "DB_MAX_OVERFLOW" not in self.model_fields_set:
            self.DB_MAX_OVERFLOW = 0
        if "DB_POOL_TIMEOUT" not in self.model_fields_set:
            self.DB_POOL_TIMEOUT = 10
        return self


def _valid_origin(value: str, schemes: set[str]) -> bool:
    try:
        parsed = urlsplit(value)
        port = parsed.port
    except ValueError:
        return False
    return (
        parsed.scheme in schemes and bool(parsed.hostname)
        and parsed.username is None and not parsed.path
        and not any(character.isspace() or character in "*?#\\" for character in value)
        and port != 0 and not parsed.netloc.endswith(":")
    )


def parse_cors_origins(v: Any) -> List[str]:
    """Helper function to parse origins for tests or standalone usage."""
    return Settings.assemble_cors_origins(v)


@lru_cache
def get_settings() -> Settings:
    """Cached singleton instance of application settings."""
    return Settings()
