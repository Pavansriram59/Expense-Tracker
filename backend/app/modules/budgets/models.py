"""Owner-scoped spending limits for historical ledger categories."""

from decimal import Decimal
from uuid import UUID

import sqlalchemy as sa
from sqlalchemy import Boolean, CheckConstraint, ForeignKey, Numeric, String, UniqueConstraint
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import GUID, Base, TimestampMixin, UUIDPrimaryKeyMixin


class Budget(Base, UUIDPrimaryKeyMixin, TimestampMixin):
    """A limit for one currency, category (or total cap), and IST calendar month."""

    __tablename__ = "budgets"
    __table_args__ = (
        UniqueConstraint("user_id", "month", "currency", "category", name="uq_budgets_category_month"),
        CheckConstraint("limit_amount > 0", name="ck_budget_limit"),
        CheckConstraint("threshold_percent BETWEEN 1 AND 100", name="ck_budget_threshold"),
    )

    user_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("users.id", ondelete="CASCADE"))
    month: Mapped[str] = mapped_column(String(7))
    category: Mapped[str] = mapped_column(String(80))
    currency: Mapped[str] = mapped_column(String(3))
    limit_amount: Mapped[Decimal] = mapped_column(Numeric(14, 2))
    threshold_percent: Mapped[int | None]
    is_standing: Mapped[bool] = mapped_column(Boolean, default=False, server_default=sa.false(), nullable=False)
    is_total: Mapped[bool] = mapped_column(Boolean, default=False, server_default=sa.false(), nullable=False)
