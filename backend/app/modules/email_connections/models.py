"""Database models for email connections and short-lived OAuth attempts."""

from datetime import datetime
from uuid import UUID

from sqlalchemy import DateTime, ForeignKey, LargeBinary, String, UniqueConstraint
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import GUID, Base, UUIDPrimaryKeyMixin


class ConnectedEmailAccount(Base, UUIDPrimaryKeyMixin):
    """One email connection per application user and provider."""

    __tablename__ = "connected_email_accounts"
    __table_args__ = (
        UniqueConstraint("user_id", "provider", name="uq_email_connection_owner"),
        UniqueConstraint("provider", "subject_digest", name="uq_email_connection_subject"),
    )

    user_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("users.id", ondelete="CASCADE"))
    provider: Mapped[str] = mapped_column(String(20))
    subject_digest: Mapped[str | None] = mapped_column(String(64))
    status: Mapped[str] = mapped_column(String(32))
    access_ciphertext: Mapped[bytes | None] = mapped_column(LargeBinary)
    refresh_ciphertext: Mapped[bytes | None] = mapped_column(LargeBinary)
    access_expires_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    refresh_expires_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


class EmailOAuthFlow(Base, UUIDPrimaryKeyMixin):
    """An OAuth attempt tied to its initiating app account and login session."""

    __tablename__ = "email_oauth_flows"
    __table_args__ = (UniqueConstraint("user_id", "provider", name="uq_email_oauth_flow_owner"),)

    user_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("users.id", ondelete="CASCADE"))
    session_id: Mapped[UUID] = mapped_column(
        GUID, ForeignKey("auth_sessions.id", ondelete="CASCADE"),
    )
    provider: Mapped[str] = mapped_column(String(20))
    platform: Mapped[str] = mapped_column(String(10))
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), index=True)
    state_digest: Mapped[str | None] = mapped_column(String(64), unique=True)
    result_digest: Mapped[str | None] = mapped_column(String(64))
    code_ciphertext: Mapped[bytes | None] = mapped_column(LargeBinary)
