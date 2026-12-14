"""Owner-scoped custom category metadata."""

from uuid import UUID

from sqlalchemy import CheckConstraint, ForeignKey, String, UniqueConstraint
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import GUID, Base, TimestampMixin, UUIDPrimaryKeyMixin


class Category(Base, UUIDPrimaryKeyMixin, TimestampMixin):
    """A category choice; historical ledger labels remain independent."""

    __tablename__ = "categories"
    __table_args__ = (
        UniqueConstraint("user_id", "direction", "name_key", name="uq_category_owner_direction_name"),
        CheckConstraint("direction IN ('INCOME', 'EXPENSE')", name="ck_category_direction"),
    )

    user_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("users.id", ondelete="CASCADE"))
    direction: Mapped[str] = mapped_column(String(7))
    name: Mapped[str] = mapped_column(String(80))
    name_key: Mapped[str] = mapped_column(String(240))
