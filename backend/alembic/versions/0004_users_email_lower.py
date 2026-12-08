"""Enforce case-insensitive user email uniqueness."""

import sqlalchemy as sa
from alembic import op

revision = "0004_users_email_lower"
down_revision = "0003_pending_candidates"
branch_labels = None
depends_on = None


def upgrade() -> None:
    """Add a unique index on the same email expression used by login."""
    op.create_index(
        "uq_users_email_lower", "users", [sa.text("lower(email)")], unique=True,
    )


def downgrade() -> None:
    """Remove the case-insensitive index without changing accounts."""
    op.drop_index("uq_users_email_lower", table_name="users")
