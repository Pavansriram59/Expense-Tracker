"""Add an auditable primary observation link without changing the ledger."""

import sqlalchemy as sa
from alembic import op

from app.db.base import GUID

revision = "0012_candidate_reconciliation"
down_revision = "0011_gmail_import_batches"
branch_labels = None
depends_on = None


def upgrade() -> None:
    """Allow an imported observation to belong to a unified review item."""
    op.add_column("transaction_candidates", sa.Column("primary_candidate_id", GUID()))
    op.add_column("transaction_candidates", sa.Column("reconciliation", sa.JSON()))
    op.create_foreign_key(
        "fk_candidate_primary", "transaction_candidates", "transaction_candidates",
        ["primary_candidate_id"], ["id"],
    )
    op.create_index("ix_transaction_candidates_primary_candidate_id", "transaction_candidates", ["primary_candidate_id"])


def downgrade() -> None:
    """Refuse to discard reconciliation decisions after use."""
    candidates = sa.table("transaction_candidates", sa.column("primary_candidate_id"), sa.column("id"))
    if op.get_bind().scalar(sa.select(candidates.c.id).where(candidates.c.primary_candidate_id.is_not(None)).limit(1)):
        raise RuntimeError("Cannot discard existing reconciliation links.")
    op.drop_index("ix_transaction_candidates_primary_candidate_id", table_name="transaction_candidates")
    op.drop_constraint("fk_candidate_primary", "transaction_candidates", type_="foreignkey")
    op.drop_column("transaction_candidates", "reconciliation")
    op.drop_column("transaction_candidates", "primary_candidate_id")
