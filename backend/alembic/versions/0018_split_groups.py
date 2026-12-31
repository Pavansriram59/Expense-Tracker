"""Add split groups, group members, and optional group link on split bills."""

import sqlalchemy as sa
from alembic import op

from app.db.base import GUID

revision = "0018_split_groups"
down_revision = "0017_standing_budgets"
branch_labels = None
depends_on = None


def upgrade() -> None:
    """Create additive split group tables and nullable split_bills.group_id."""
    op.create_table(
        "split_groups",
        sa.Column("id", GUID(), primary_key=True),
        sa.Column("user_id", GUID(), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
        sa.Column("name", sa.String(150), nullable=False),
        sa.Column("description", sa.String(500), nullable=True),
        sa.Column("archived", sa.Boolean(), server_default=sa.false(), nullable=False),
        sa.Column("version", sa.Integer(), server_default="1", nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=False),
    )
    op.create_index("ix_split_groups_user_id", "split_groups", ["user_id"])
    op.create_table(
        "split_group_members",
        sa.Column("group_id", GUID(), sa.ForeignKey("split_groups.id", ondelete="CASCADE"), primary_key=True),
        sa.Column("friend_id", GUID(), sa.ForeignKey("friends.id"), primary_key=True),
    )
    op.create_index("ix_split_group_members_friend_id", "split_group_members", ["friend_id"])
    op.add_column("split_bills", sa.Column("group_id", GUID(), nullable=True))
    op.create_index("ix_split_bills_group_id", "split_bills", ["group_id"])
    op.create_foreign_key(
        "fk_split_bills_group_id_split_groups",
        "split_bills",
        "split_groups",
        ["group_id"],
        ["id"],
    )


def downgrade() -> None:
    """Refuse downgrade if any split bill is still linked to a group."""
    count = op.get_bind().execute(sa.text("SELECT count(*) FROM split_bills WHERE group_id IS NOT NULL")).scalar_one()
    if count:
        raise RuntimeError("Cannot downgrade while split bills reference groups. Clear group links first.")
    op.drop_constraint("fk_split_bills_group_id_split_groups", "split_bills", type_="foreignkey")
    op.drop_index("ix_split_bills_group_id", table_name="split_bills")
    op.drop_column("split_bills", "group_id")
    op.drop_index("ix_split_group_members_friend_id", table_name="split_group_members")
    op.drop_table("split_group_members")
    op.drop_index("ix_split_groups_user_id", table_name="split_groups")
    op.drop_table("split_groups")
