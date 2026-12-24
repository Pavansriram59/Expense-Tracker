# PostgreSQL provider selection and controlled cutover

Supabase is the production default. Neon remains available with explicit `DB_PROVIDER=neon`. Neither provider replicates the other. Pin Neon on Render and in the migration environment before upgrading an existing Neon deployment that is not ready to switch. A restart selects one database; a missing URL or connection failure does not trigger fallback. An empty Supabase project can be used for an independently initialized environment, but must not replace a production database until its data is verified. Neither a provider setting nor Alembic recovers data from an unavailable database. Without an accessible source or a current backup, recovery is limited to the last verified backup (if any).

## Configure Supabase

1. Create a **Supabase Free** project in an appropriate region. Use the PostgreSQL database, not Supabase Auth, REST, API keys, or the SDK. In the dashboard disable the Data API for this FastAPI-only project, or explicitly remove the app schema from its exposed schemas and verify anonymous/authenticated Supabase API roles have no app-table privileges. Audit default privileges as well as existing grants. FastAPI's owner checks are not a substitute for disabling direct API exposure.
2. In **Connect**, copy **Session pooler** (port 5432) for Render. Keep its provided hostname and username format (typically `role.project-ref`); URL-encode special characters in passwords. Direct Postgres uses port 5432 but can require IPv6; use it only from a verified IPv6-capable runner or network. For Alembic, backups and restores use direct, or the session pooler where direct is unreachable. Do not use transaction mode (6543): Supabase's shared transaction pooler does not support prepared statements, and SQLAlchemy's asyncpg dialect prepares statements even when its cache is disabled. See [Supabase connection modes and certificates](https://supabase.com/docs/guides/database/connecting-to-postgres).
3. Use a distinct migration/owner role and least-privilege runtime login. Give the runtime role CONNECT, USAGE on the application schema, application-table DML and necessary sequence privileges; no DDL, managed admin memberships, or writes to `alembic_version`. Set future object grants as the object owner and verify there are no API-role grants. Check that `SELECT current_schema()` returns `public` for both roles; the existing migrations and models use unqualified app table names. PostgreSQL TLS checks certificate and hostname; use trusted system roots or the Supabase CA from the dashboard with `sslrootcert` if needed. Keep the hostname rather than connecting by IP. If a private CA is required, supply its public certificate in a trusted runtime-readable file; never include credentials in the image.
4. Set `ENVIRONMENT=production` and `DB_PROVIDER=supabase` in the trusted migration environment, plus `SUPABASE_MIGRATION_DATABASE_URL`. For a **fresh independently initialized database**, verify `public` is writable for the migration owner and contains no conflicting app objects. From the backend directory run `python -m alembic heads`, `python -m alembic current`, then, only after approval, `python -m alembic upgrade head` and `python -m alembic current --check-heads`. The same 16 revisions use standard PostgreSQL DDL and data checks, with no app-specific extensions or custom schema creation. Do not initialize app tables first if restoring a full app schema/data dump instead.
5. On Render, set `ENVIRONMENT=production`, `DB_PROVIDER=supabase`, and `SUPABASE_DATABASE_URL` only at the approved restart. Do not set migration credentials on Render. Keep the existing image and startup command. Apply the conservative defaults (2 app pool connections per process, no overflow); connection pre-ping replaces stale connections but cannot replay interrupted writes. Keep existing JWT and Gmail credential/encryption settings. Use `/health` for liveness and `/health/db` plus authorized application reads for verification.

## Backup, restore, and validation

- Rehearse on a disposable project first. Confirm PostgreSQL source/target versions and use a `pg_dump` version at least as new as the source, with a target that supports the dumped schema. Check relevant locale/collation and data capacity. Use direct or session endpoints, a reviewed migration role, and a protected password file or secret injection (`PGPASSFILE`, `PGHOST`, `PGPORT`, `PGUSER`, `PGDATABASE`, `PGSSLMODE=verify-full`, and `PGSSLROOTCERT` as appropriate). Do not pass full credential URLs in commands or enable shell tracing.
- With the source confirmed and writes frozen, take a custom-format dump. For a dedicated application database using `public`, standard examples are:

  ```sh
  pg_dump --format=custom --schema=public --no-owner --no-privileges --file=app.dump
  pg_restore --list app.dump > app.list
  ```

  Review the archive TOC and verify all application tables, data, sequences, sequence values, constraints, indexes and `alembic_version` are included. Exclude non-app objects and any create/comment entry for the already-existing managed `public` schema from the restore list; keep required app-owned entries. Do not dump or replace Supabase-managed schemas. If the source shares `public` with other apps, use a reviewed app-object inventory instead of restoring everything. Encrypt dumps at rest, restrict access, keep integrity hashes, and define and test a retention and deletion policy. Store encryption keys separately from dumps, using the original key IDs and bytes.
- Change the client environment to the **confirmed fresh destination**, verify no app tables already exist, and after approval restore using the reviewed list:

  ```sh
  pg_restore --use-list=app.list --single-transaction --exit-on-error --no-owner --no-privileges --dbname=postgres app.dump
  ```

  Replace `postgres` with the confirmed destination database name. Do not use `--clean`, `--create`, `TRUNCATE` or a blind stamp. Reapply least-privilege grants under the destination owner. Verify `current --check-heads` and the restored revision before any later upgrade; if the backup is behind, upgrade only as an approved migration after verifying the recorded revision.
- Compare exact per-table counts and primary-key sets (or approved digests), FK relationships and orphan checks, sequence positions, and money balances and ledger totals by owner, account and currency using decimal comparisons. Check split shares, receivables and settlements, pending/duplicate state, budgets/goals, recurring activity, analytics, Gmail import history and cursors, owner isolation and authenticated reads. Compare encrypted values without printing them and verify decryption with the retained keys in a controlled environment. If providers differ before the switch, do not enable writes.
- Supabase Free can pause a project after a week of low activity; check its dashboard and restore service if paused. Do not rely on downloadable managed backups or point-in-time recovery on Free; maintain and rehearse independent off-site backups. Compare current [pausing rules](https://supabase.com/docs/guides/platform/free-project-pausing) and [backup limitations](https://supabase.com/docs/guides/deployment/going-into-prod) before rollout.

## Cutover and rollback

1. Obtain explicit approval and schedule a maintenance/write freeze on the source, including clients and the optional Gmail worker. Freeze writes through data capture and validation; do not stop only the web UI. If the source is down, use an explicitly approved independent recovery point and communicate the potential data gap.
2. Restore and verify the destination while traffic is blocked. Change only the active provider and runtime URL; restart the same Render release. Confirm the intended target via operational checks without logging DSNs. Keep the source intact and frozen while validating. Release traffic only after sign-off.
3. To switch back, set `DB_PROVIDER=neon` and `NEON_DATABASE_URL`, then restart after the same checks. If Supabase received writes, the old Neon snapshot is now stale: freeze writes, migrate back to a verified destination and reconcile before resuming. A simple environment reversal is safe only if no data diverged. Do not treat independent providers as high availability.

## Troubleshooting

| Error | Check |
| --- | --- |
| TLS fails | Use the dashboard hostname and the right trust store; verify certificate and hostname, never weaken TLS. |
| No route or timeout | Check direct IPv6 reachability, project pause status, Free limits, and Render egress. Use session mode for IPv4. |
| Prepared statement errors | Ensure port 5432 and the dashboard's **Session** connection string rather than Transaction mode. |
| Authentication or DDL denied | Check the pooler username suffix, percent-encoding, selected provider, role grants and correct project. Use the separate migration role for DDL. |
