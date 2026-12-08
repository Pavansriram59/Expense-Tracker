"""Persist connected email accounts and single-use OAuth exchanges."""

import sqlalchemy as sa
from alembic import op

from app.db.base import GUID

revision = "0006_email_connections"
down_revision = "0005_auth_sessions"
branch_labels = None
depends_on = None


def upgrade() -> None:
    """Create credential and short-lived flow stores."""
    op.create_table(
        "connected_email_accounts",
        sa.Column("id", GUID(), primary_key=True),
        sa.Column("user_id", GUID(), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
        sa.Column("provider", sa.String(20), nullable=False),
        sa.Column("subject_digest", sa.String(64)),
        sa.Column("status", sa.String(32), nullable=False),
        sa.Column("access_ciphertext", sa.LargeBinary()),
        sa.Column("refresh_ciphertext", sa.LargeBinary()),
        sa.Column("access_expires_at", sa.DateTime(timezone=True)),
        sa.Column("refresh_expires_at", sa.DateTime(timezone=True)),
        sa.UniqueConstraint("user_id", "provider", name="uq_email_connection_owner"),
        sa.UniqueConstraint("provider", "subject_digest", name="uq_email_connection_subject"),
    )
    op.create_table(
        "email_oauth_flows",
        sa.Column("id", GUID(), primary_key=True),
        sa.Column("user_id", GUID(), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
        sa.Column(
            "session_id", GUID(), sa.ForeignKey("auth_sessions.id", ondelete="CASCADE"), nullable=False,
        ),
        sa.Column("provider", sa.String(20), nullable=False),
        sa.Column("platform", sa.String(10), nullable=False),
        sa.Column("expires_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("state_digest", sa.String(64), unique=True),
        sa.Column("result_digest", sa.String(64)),
        sa.Column("code_ciphertext", sa.LargeBinary()),
        sa.UniqueConstraint("user_id", "provider", name="uq_email_oauth_flow_owner"),
    )
    op.create_index("ix_email_oauth_flows_expires_at", "email_oauth_flows", ["expires_at"])


def downgrade() -> None:
    """Remove the connection and authorization flow tables."""
    op.drop_table("email_oauth_flows")
    op.drop_table("connected_email_accounts")
