"""Public Gmail connection and OAuth flow payloads."""

from datetime import datetime
from typing import Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, SecretStr

Platform = Literal["android", "angular"]
ConnectionState = Literal["disconnected", "connected", "reauthorization_required", "revocation_pending"]


class AuthorizationRequest(BaseModel):
    """Choose one of the two configured return destinations."""

    model_config = ConfigDict(extra="forbid")
    platform: Platform


class AuthorizationResponse(BaseModel):
    """Start an OAuth attempt in the system browser."""

    flow_id: UUID
    authorization_url: str
    expires_at: datetime


class CompletionRequest(BaseModel):
    """Prove possession of the browser result from the initiating app session."""

    model_config = ConfigDict(extra="forbid")
    flow_id: UUID
    result: SecretStr = Field(min_length=43, max_length=43)


class ConnectionStatus(BaseModel):
    """Connection state without provider identifiers or credentials."""

    provider: Literal["gmail"] = "gmail"
    status: ConnectionState
    scopes: tuple[str, ...] = ()


class ConnectionSyncStatus(ConnectionStatus):
    """Public connection status including the last clean import for this mailbox."""

    last_successful_sync_at: datetime | None = None
