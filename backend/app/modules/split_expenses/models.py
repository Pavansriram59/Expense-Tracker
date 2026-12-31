"""Friends, split bills, current allocations and their correction history."""

from decimal import Decimal
from uuid import UUID

from sqlalchemy import JSON, CheckConstraint, ForeignKey, Numeric, String
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import GUID, Base, TimestampMixin, UUIDPrimaryKeyMixin


class Friend(Base, UUIDPrimaryKeyMixin, TimestampMixin):
    """Private contact; archival preserves historical foreign keys."""

    __tablename__ = "friends"
    user_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("users.id", ondelete="CASCADE"), index=True)
    name: Mapped[str] = mapped_column(String(150))
    archived: Mapped[bool] = mapped_column(default=False)


class SplitGroup(Base, UUIDPrimaryKeyMixin, TimestampMixin):
    """Owner-private group organizing friends and split bills."""

    __tablename__ = "split_groups"
    user_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("users.id", ondelete="CASCADE"), index=True)
    name: Mapped[str] = mapped_column(String(150))
    description: Mapped[str | None] = mapped_column(String(500), nullable=True)
    archived: Mapped[bool] = mapped_column(default=False)
    version: Mapped[int] = mapped_column(default=1)


class SplitGroupMember(Base):
    """Friend membership inside an owner-private split group."""

    __tablename__ = "split_group_members"
    group_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("split_groups.id", ondelete="CASCADE"), primary_key=True)
    friend_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("friends.id"), primary_key=True, index=True)


class SplitBill(Base, UUIDPrimaryKeyMixin, TimestampMixin):
    """One allocation per canonical expense."""

    __tablename__ = "split_bills"
    __table_args__ = (
        CheckConstraint(
            "gross_amount > 0 AND refunded_amount >= 0 AND personal_amount >= 0"
            " AND refunded_amount + personal_amount <= gross_amount",
            name="ck_split_amounts",
        ),
        CheckConstraint("strategy IN ('EQUAL', 'EXACT', 'PERCENTAGE')", name="ck_split_strategy"),
    )

    user_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("users.id", ondelete="CASCADE"), index=True)
    transaction_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("transactions.id"), unique=True)
    group_id: Mapped[UUID | None] = mapped_column(GUID, ForeignKey("split_groups.id"), nullable=True, index=True)
    gross_amount: Mapped[Decimal] = mapped_column(Numeric(14, 2))
    refunded_amount: Mapped[Decimal] = mapped_column(Numeric(14, 2), default=0)
    personal_amount: Mapped[Decimal] = mapped_column(Numeric(14, 2))
    strategy: Mapped[str] = mapped_column(String(10))
    version: Mapped[int] = mapped_column(default=1)


class SplitMember(Base):
    """A friend allocation and its net cash collections."""

    __tablename__ = "split_bill_members"
    __table_args__ = (
        CheckConstraint("amount >= settled_amount AND settled_amount >= 0", name="ck_split_member_amounts"),
    )

    split_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("split_bills.id", ondelete="CASCADE"), primary_key=True)
    friend_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("friends.id"), primary_key=True, index=True)
    amount: Mapped[Decimal] = mapped_column(Numeric(14, 2))
    settled_amount: Mapped[Decimal] = mapped_column(Numeric(14, 2), default=0)


class SplitRevision(Base):
    """Append-only allocation snapshot for audits and corrections."""

    __tablename__ = "split_revisions"
    split_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("split_bills.id", ondelete="CASCADE"), primary_key=True)
    version: Mapped[int] = mapped_column(primary_key=True)
    snapshot: Mapped[dict] = mapped_column(JSON)
