# Phase 11 enhancement — alternate PostgreSQL provider

Added explicit Supabase selection while retaining Neon as the production default and keeping local Compose independent. Both providers share the asyncpg engine and Alembic history. The [cutover runbook](../../../docs/DATABASE_PROVIDER_SWITCHING.md) covers independent data stores, restore, validation, and approval. Hosted connectivity and cutover are unverified. No cloud action was taken.
