"""Persist login sessions and shared authentication rate limits."""

import sqlalchemy as sa
from alembic import op

from app.db.base import GUID

revision = "0005_auth_sessions"
down_revision = "0004_users_email_lower"
branch_labels = None
depends_on = None


def upgrade() -> None:
    """Backfill a session per legacy family and add shared rate counters."""
    op.create_table(
        "auth_sessions",
        sa.Column("id", GUID(), primary_key=True),
        sa.Column("user_id", GUID(), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
        sa.Column("expires_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("revocation_reason", sa.String(16)),
    )
    op.create_index("ix_auth_sessions_user_id", "auth_sessions", ["user_id"])
    op.execute(
        """
        INSERT INTO auth_sessions (id, user_id, expires_at, revocation_reason)
        SELECT family_id, user_id,
               COALESCE(MAX(expires_at) FILTER (WHERE NOT revoked), MAX(expires_at)),
               CASE WHEN COUNT(*) FILTER (WHERE NOT revoked) = 1 THEN NULL ELSE 'legacy' END
        FROM refresh_tokens
        GROUP BY family_id, user_id
        """
    )
    op.create_foreign_key(
        "fk_refresh_tokens_auth_session", "refresh_tokens", "auth_sessions",
        ["family_id"], ["id"], ondelete="CASCADE",
    )
    op.create_table(
        "auth_rate_buckets",
        sa.Column("key", sa.String(64), primary_key=True),
        sa.Column("expires_at", sa.BigInteger(), nullable=False),
        sa.Column("attempts", sa.Integer(), nullable=False),
    )
    op.create_index("ix_auth_rate_buckets_expires_at", "auth_rate_buckets", ["expires_at"])


def downgrade() -> None:
    """Preserve family revocation in legacy rows before removing session tables."""
    op.execute(
        """
        UPDATE refresh_tokens SET revoked = TRUE
        WHERE family_id IN (SELECT id FROM auth_sessions WHERE revocation_reason IS NOT NULL)
        """
    )
    op.drop_constraint("fk_refresh_tokens_auth_session", "refresh_tokens", type_="foreignkey")
    op.drop_table("auth_rate_buckets")
    op.drop_table("auth_sessions")
