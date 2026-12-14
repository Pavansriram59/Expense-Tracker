"""Persistent, owner-scoped financial accounts."""

from datetime import datetime
from decimal import Decimal
from uuid import UUID

from sqlalchemy import CheckConstraint, DateTime, ForeignKey, Numeric, String
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import GUID, Base, TimestampMixin, UUIDPrimaryKeyMixin


class Account(Base, UUIDPrimaryKeyMixin, TimestampMixin):
    """A signed balance position, independent of ledger income and expenses."""

    __tablename__ = "accounts"
    __table_args__ = (
        CheckConstraint(
            "account_type IN ('BANK', 'CASH', 'CREDIT_CARD', 'UPI_WALLET')",
            name="ck_accounts_type",
        ),
        CheckConstraint(
            "(account_type = 'CREDIT_CARD' AND opening_balance <= 0) OR "
            "(account_type <> 'CREDIT_CARD' AND opening_balance >= 0)",
            name="ck_accounts_opening_sign",
        ),
    )

    user_id: Mapped[UUID] = mapped_column(
        GUID, ForeignKey("users.id", ondelete="CASCADE"), index=True
    )
    name: Mapped[str] = mapped_column(String(100))
    account_type: Mapped[str] = mapped_column(String(20))
    currency: Mapped[str] = mapped_column(String(3))
    opening_balance: Mapped[Decimal] = mapped_column(Numeric(14, 2))
    current_balance: Mapped[Decimal] = mapped_column(Numeric(14, 2))
    account_number_suffix: Mapped[str | None] = mapped_column(String(4))
    archived_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
