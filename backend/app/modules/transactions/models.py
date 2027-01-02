"""The canonical ledger and its append-only financial audit."""

from datetime import datetime
from decimal import Decimal
from uuid import UUID

from sqlalchemy import (
    JSON,
    CheckConstraint,
    DateTime,
    ForeignKey,
    ForeignKeyConstraint,
    Index,
    Numeric,
    String,
    UniqueConstraint,
)
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import GUID, Base, TimestampMixin, UUIDPrimaryKeyMixin


class Transaction(Base, UUIDPrimaryKeyMixin, TimestampMixin):
    """One posted or voided payment or two-legged transfer."""

    __tablename__ = "transactions"
    __table_args__ = (
        UniqueConstraint("user_id", "request_key", name="uq_transactions_request"),
        CheckConstraint(
            "amount > 0 AND original_amount > 0", name="ck_transaction_positive"
        ),
        CheckConstraint(
            "transaction_type IN ('INCOME', 'EXPENSE', 'TRANSFER')",
            name="ck_transaction_type",
        ),
        CheckConstraint(
            "(transaction_type = 'TRANSFER' AND to_account_id IS NOT NULL AND to_account_id <> account_id)"
            " OR (transaction_type <> 'TRANSFER' AND to_account_id IS NULL)",
            name="ck_transaction_legs",
        ),
        Index("ix_transactions_owner_date", "user_id", "transaction_date", "id"),
    )

    user_id: Mapped[UUID] = mapped_column(
        GUID, ForeignKey("users.id", ondelete="CASCADE")
    )
    account_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("accounts.id"))
    to_account_id: Mapped[UUID | None] = mapped_column(GUID, ForeignKey("accounts.id"))
    transaction_type: Mapped[str] = mapped_column(String(8))
    currency: Mapped[str] = mapped_column(String(3))
    amount: Mapped[Decimal] = mapped_column(Numeric(14, 2))
    original_amount: Mapped[Decimal] = mapped_column(Numeric(14, 2))
    transaction_date: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    category: Mapped[str | None] = mapped_column(String(80))
    description: Mapped[str | None] = mapped_column(String(200))
    notes: Mapped[str | None] = mapped_column(String(1000))
    payment_method: Mapped[str | None] = mapped_column(String(40))
    version: Mapped[int]
    voided_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    request_key: Mapped[str | None] = mapped_column(String(128))
    request_hash: Mapped[str | None] = mapped_column(String(64))

    @property
    def status(self) -> str:
        """Expose the status without duplicating the void marker."""
        return "CONFIRMED" if self.voided_at is None else "VOIDED"


class LedgerAudit(Base):
    """Immutable snapshot after each successful canonical mutation."""

    __tablename__ = "transaction_revisions"

    transaction_id: Mapped[UUID] = mapped_column(
        GUID, ForeignKey("transactions.id", ondelete="CASCADE"), primary_key=True
    )
    version: Mapped[int] = mapped_column(primary_key=True)
    operation: Mapped[str] = mapped_column(String(16))
    recorded_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    snapshot: Mapped[dict] = mapped_column(JSON)


class EditReceipt(Base):
    """Owner-scoped acknowledgement referencing the exact applied audit revision."""

    __tablename__ = "transaction_edit_receipts"
    __table_args__ = (
        ForeignKeyConstraint(
            ["transaction_id", "version"],
            ["transaction_revisions.transaction_id", "transaction_revisions.version"],
            ondelete="CASCADE",
        ),
        Index("ix_transaction_edit_receipts_revision", "transaction_id", "version"),
    )

    user_id: Mapped[UUID] = mapped_column(
        GUID, ForeignKey("users.id", ondelete="CASCADE"), primary_key=True
    )
    mutation_key: Mapped[str] = mapped_column(String(128), primary_key=True)
    request_hash: Mapped[str] = mapped_column(String(64))
    transaction_id: Mapped[UUID] = mapped_column(GUID)
    version: Mapped[int]


class MerchantCategoryRule(Base, UUIDPrimaryKeyMixin, TimestampMixin):
    """Owner-scoped learned mapping from normalized payee/VPA to category label."""

    __tablename__ = "merchant_category_rules"
    __table_args__ = (
        UniqueConstraint(
            "user_id",
            "direction",
            "normalized_payee",
            name="uq_merchant_category_rule",
        ),
        CheckConstraint(
            "direction IN ('INCOME', 'EXPENSE')",
            name="ck_merchant_category_rule_direction",
        ),
    )

    user_id: Mapped[UUID] = mapped_column(
        GUID, ForeignKey("users.id", ondelete="CASCADE"), index=True
    )
    direction: Mapped[str] = mapped_column(String(8))
    normalized_payee: Mapped[str] = mapped_column(String(200))
    category: Mapped[str] = mapped_column(String(80))
