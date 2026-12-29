# Deployment: Render Free and managed PostgreSQL

Render runs **only the FastAPI container**. The selected PostgreSQL database holds the application state. The Angular host serves the SPA and proxies its API paths; Android uses the Render HTTPS API directly. Nothing in this setup requires a persistent Render filesystem, paid worker, cron, pre-deploy command, or Render shell. The local Compose files are not used on Render.

Supabase is the default in production. Follow the [Supabase setup and controlled switching runbook](DATABASE_PROVIDER_SWITCHING.md) before changing an existing deployment. **To keep an existing deployment on Neon, explicitly set `DB_PROVIDER=neon` on Render and in its migration environment before deploying this release.** An outage never changes providers.

## 1. Prepare the database

For the default Supabase deployment, follow the [Supabase setup](DATABASE_PROVIDER_SWITCHING.md#configure-supabase). To use Neon instead, explicitly set `DB_PROVIDER=neon` and follow the steps below.

1. Create a **Free** Neon project in a region close to the Render service. Use PostgreSQL 16 if available to match local Compose. Choose the database and branch explicitly; use a separate non-production branch or project for rehearsal. A branch copied from production can contain real user data; do not use such a branch for a demo.
2. In **Connect**, obtain the **direct** URL for the schema owner/migration role by turning off connection pooling. Keep it in a restricted local or CI secret named `NEON_MIGRATION_DATABASE_URL`. Do not set it on Render.
3. Create a separate login role for the API. Creating it with SQL avoids granting the managed admin memberships that can accompany roles created through the Neon console. For example, as the database owner in a trusted `psql` session, substituting your database name:

   ```sql
   CREATE ROLE finance_runtime LOGIN;
   \password finance_runtime
   GRANT CONNECT ON DATABASE finance TO finance_runtime;
   GRANT USAGE ON SCHEMA public TO finance_runtime;
   ```

4. Apply migrations as described below. Then, as the role that owns the application schema objects, grant only the privileges needed by the API:

   ```sql
   GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO finance_runtime;
   GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO finance_runtime;
   ALTER DEFAULT PRIVILEGES IN SCHEMA public
     GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO finance_runtime;
   ALTER DEFAULT PRIVILEGES IN SCHEMA public
     GRANT USAGE, SELECT ON SEQUENCES TO finance_runtime;
   REVOKE ALL ON TABLE public.alembic_version FROM finance_runtime;
   ```

   Verify that the runtime role cannot create objects in `public` or modify `alembic_version`. Default privileges apply only to future objects created by the role that executed them. Use a dedicated application database so these grants do not cover unrelated data.
5. Get the **pooled** URL for the runtime role (enable pooling in **Connect**; its hostname has `-pooler`). If the Connect panel does not list a SQL-created role, select the right database and pooled endpoint, then substitute that role and its URL-encoded password using your secret manager. Set this URL as Render's `NEON_DATABASE_URL`. A direct runtime URL with the same least-privilege role is also supported. Do not replace the host with an IP or disable TLS.

The backend accepts `postgresql://`, `postgres://`, and `postgresql+asyncpg://` URLs. For Neon and production PostgreSQL it verifies both the CA and hostname, including when the dashboard URL says `sslmode=require`. The Neon dashboard's libpq `channel_binding` option is not passed to asyncpg; the TLS check is still enforced. If policy requires enforcing PostgreSQL channel binding, this driver configuration does not meet that policy. Managed public endpoints normally use system roots; `sslrootcert` overrides them for a controlled CA. The Neon pooler supports protocol-level prepared statements; avoid session-level state such as persistent `SET`, session advisory locks, and temp tables across transactions. Existing application row locks and transactions do not require session affinity.

## 2. Apply migrations outside Render

1. Review the release commit and migration history. Confirm the exact provider project, database, endpoint and, for Neon, branch. For an existing database, record its current Alembic revision and verify a usable restore point or encrypted backup before any upgrade. Rehearse on disposable PostgreSQL or a non-production managed database first.
2. From `backend/`, in a trusted Python 3.12 environment, install `requirements.lock`. Set `ENVIRONMENT=production`, the same `DB_PROVIDER` as the intended deployment, and that provider's migration URL. Use environment or protected secret injection, not shell history, process arguments, or checked-in files. Alembic does not need the application URL, JWT key, OAuth secrets, or AES keyring. Do not set migration credentials on Render.
3. Compare the repository head and target revision. Run the write command only after operator approval, with one operator or a CI concurrency lock for that database. Disable concurrent deploys and coordinate writes if an upgrade is incompatible with the currently deployed application.

   ```sh
   python -m pip install -r requirements.lock
   python -m alembic heads
   python -m alembic current
   # Approved write on the confirmed target only:
   python -m alembic upgrade head
   python -m alembic current --check-heads
   ```

   An empty `current` is expected on a fresh database. Investigate unexpected revisions rather than stamping them. Several historical revisions inspect data during upgrade, so `upgrade head --sql` is not an end-to-end rehearsal. Do not use offline SQL output as a substitute for testing against a real disposable PostgreSQL database.
4. Check the runtime grants and clear the migration DSN from the shell/job when done. Render startup never creates tables or runs Alembic; a green liveness check alone does not confirm that migrations ran.

## 3. Configure the Render web service

1. Create a **Web Service** from the Git repository and intentionally select the reviewed release branch. Use **Docker**, **Free**, and a region near the selected database. Keep **Auto-Deploy off** so publishing Git changes does not deploy them.
2. Set **Root Directory** to `backend`, **Dockerfile Path** to `./Dockerfile`, and **Docker Build Context** to `.`. Docker paths are relative to the root directory. Leave **Docker Command** blank to use the image command. There is no Blueprint because these manual settings keep the Free plan and rollout explicit.
3. Set **Health Check Path** to `/health`. It is unauthenticated and returns only status and public app metadata, without touching the database. Use `/health/db` separately during verification; it reports sanitized readiness and has a short deadline, so an initial cold database can legitimately yield 503.
4. Add the settings below through Render's environment settings. Render terminates public HTTPS and injects `PORT`; clients use the HTTPS hostname, not the internal port. The image listens on all container interfaces, defaults to port 8000 locally, writes logs to stdout/stderr and handles SIGTERM as PID 1.
5. Start the first manual deploy only after migrations and configuration are ready. Do not log OAuth callback query strings at any proxy or edge you control. Uvicorn access logging is disabled in the image. If the hosting platform exposes request logs containing sensitive callback queries and you cannot suppress or redact them, keep Gmail disabled.

### Environment variables

| Variable | Where and when | Value or default |
| --- | --- | --- |
| `ENVIRONMENT`, `DEBUG` | Required on Render | `production`, `false` |
| `DB_PROVIDER` | Runtime and migration | `supabase` by default in production; explicitly set `neon` to select Neon. Omit locally or set `local`. |
| `NEON_DATABASE_URL`, `SUPABASE_DATABASE_URL` | Runtime only | Set the selected provider's application URL. Prefer Neon pooled and Supabase session. |
| `SECRET_KEY` | Required on Render | Stable random JWT signing secret, at least 32 bytes; retain across redeploys |
| `BROWSER_SESSION_ORIGIN` | Required for the recommended Angular proxy | One exact HTTPS frontend origin, no trailing slash or path |
| `CORS_ORIGINS` | Optional on Render | Exact HTTPS origins, comma-separated or JSON. If needed, use the deployed frontend origin; never `*`. May be empty for the same-origin proxy plus native Android. |
| `NEON_MIGRATION_DATABASE_URL`, `SUPABASE_MIGRATION_DATABASE_URL` | Alembic only | Set the selected provider's schema-owner URL. Neon requires direct; Supabase supports direct or session. |
| `DATABASE_URL`, `MIGRATION_DATABASE_URL` | Legacy/local | Remain supported for Neon when the corresponding named variable is absent and for local development. Supabase never reads these. |
| `DB_POOL_SIZE`, `DB_MAX_OVERFLOW`, `DB_POOL_TIMEOUT`, `DB_CONNECT_TIMEOUT` | Optional | Production defaults: 2 connections, no overflow, 10 s for pool acquisition and 10 s to connect. Connection `connect_timeout` in the URL can override the last value. |
| `FORWARDED_ALLOW_IPS` | Optional | Default `127.0.0.1`. Set only verified immediate proxy addresses/CIDRs whose forwarding headers are controlled. Do not assume Render or the Angular proxy sanitizes the full chain; never trust all peers. |
| `ACCESS_TOKEN_EXPIRE_MINUTES`, `REFRESH_TOKEN_EXPIRE_DAYS` | Optional | Default/max 15 minutes and 7 days |
| `LOG_LEVEL`, `LOG_FORMAT` | Optional | `INFO`, `json` by default; keep provider/body/query logging off |
| `PROJECT_NAME`, `VERSION`, `API_V1_STR` | Optional | Existing defaults; keep `API_V1_STR=/api/v1` for both clients unless all paths are deliberately coordinated |
| `PORT` | Platform-provided | Render supplies it; local fallback 8000 |
| `POSTGRES_SERVER`, `POSTGRES_PORT`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `POSTGRES_DB` | Local/Compose | Fallback when the URL is not set locally. Do not use them instead of a production URL. |
| `GMAIL_OAUTH_ENABLED`, `GMAIL_IMPORT_ENABLED`, `GMAIL_BACKGROUND_ENABLED` | Optional Gmail gates | All default to `false`; keep background continuation off on Free unless best-effort execution is acceptable |
| `GOOGLE_OAUTH_CLIENT_ID`, `GOOGLE_OAUTH_CLIENT_SECRET`, `GOOGLE_OAUTH_REDIRECT_URI` | Required if Gmail OAuth is enabled | Google **Web application** client and exact HTTPS API callback URL |
| `GMAIL_ANGULAR_RETURN_URL`, `GMAIL_ANDROID_RETURN_URL` | Required if Gmail OAuth is enabled | HTTPS frontend `/settings/gmail` and HTTPS App Link `/gmail`, respectively |
| `ENCRYPTION_PROVIDER`, `AES_GCM_ACTIVE_KEY_ID`, `AES_GCM_KEYS_JSON` | Required keyring for Gmail on default provider | `aes_gcm` is the default. Supply a JSON map of key IDs to Base64-encoded 32-byte keys and set the active ID. |
| `GCP_KMS_KEY_NAME` | Only if explicitly using `google_cloud_kms` | Existing CryptoKey plus separately provisioned ADC; not needed for AES-GCM |

When using a proxy, confirm the API sees the expected client-address behavior before relying on per-address rate limits. With no trustworthy forwarded peer configuration, traffic can share a proxy address and hit a shared rate budget; prefer trusted edge rate limiting where available rather than wildcard trust. Set exact public URLs in OAuth; do not derive them from forwarded headers.

## 4. Connect Angular and Android

For the production TrueSpend Worker, follow the [Cloudflare Workers deployment guide](CLOUDFLARE_WORKERS_DEPLOYMENT.md) for the specific Render URL, build settings, origin, and OAuth configuration.

**Angular:** From `web/`, use the Node version allowed in `package.json`, run `npm ci` and `npm run build -- --configuration production`. Publish `dist/finance/browser` to a separate HTTPS frontend host. The existing Angular production environment intentionally uses the relative `/api/v1` API root; no client secret or backend-specific source edit is needed.

- On the frontend host, configure a **server-side proxy/rewrite** for `/api/v1/*` to `https://<render-service>.onrender.com/api/v1/*`, with the rule evaluated **before** the SPA fallback. Use the Render hostname for upstream TLS and Host. Preserve the browser's `Origin`, `X-Canopy-Session`, cookies, authorization and response `Set-Cookie`. Preserve request methods, query strings, and response status, and disable caching for API requests. Use a host that supports authenticated proxying; a redirect or static-only host without a proxy is not sufficient.
- Serve `index.html` for client-side routes such as `/settings/gmail`. Set Render's `BROWSER_SESSION_ORIGIN` to the deployed frontend's exact origin. If CORS is needed for other API consumers, allow only exact HTTPS origins. Do not change the Angular API base to a cross-origin URL: browser authentication relies on the existing first-party Secure, HttpOnly, SameSite=Strict refresh cookie.
- Verify login, reload/refresh, and logout in a browser. Confirm that `Set-Cookie` is accepted at the **frontend** hostname and that there are no cross-origin redirects or cache hits on API requests. If the frontend proxy times out sooner than Render, its deadline governs browser requests.

**Android:** Set Gradle property or environment variable `FINANCE_RELEASE_API_BASE_URL=https://<render-service>.onrender.com/api/v1/` (the trailing slash is required). Debug builds also default to `https://truespend-zez7.onrender.com/api/v1/`; override `FINANCE_DEBUG_API_BASE_URL` (e.g. `http://10.0.2.2:8000/api/v1/` for emulator or `http://127.0.0.1:8000/api/v1/` with `adb reverse`) for local backend testing. For Gmail also set `FINANCE_GMAIL_ANDROID_HOST` to the hostname of `GMAIL_ANDROID_RETURN_URL`. Serve `/.well-known/assetlinks.json` on that HTTPS host without redirects, with the installed app's package name and signing-certificate SHA-256 fingerprint. Debug and release have different package names and may use different certificates. The APK contains public endpoints only; bearer session handling is unchanged.

## 5. Enable Gmail only after its release gates are met

1. In Google Cloud enable the Gmail API and configure the consent screen and a **Web application** OAuth client. Add exactly `https://<render-service>.onrender.com/api/v1/email-connections/gmail/callback` as an authorized redirect URI (scheme, host, path, and trailing slash must match `GOOGLE_OAUTH_REDIRECT_URI`). Do **not** register the Angular or Android return URL as that redirect.
2. Set the Gmail variables above. Example return paths are `https://<angular-host>/settings/gmail` and `https://<app-link-host>/gmail`. Verify App Links and SPA fallback before enabling. The existing backend consumes single-use state, uses S256 PKCE, returns an opaque session-bound proof to the selected client, and exchanges and stores provider tokens only on the server.
3. Keep the existing scopes `openid` and `gmail.readonly`. Gmail read-only is a **restricted** scope; public external production use needs Google's applicable OAuth verification, and server-side storage or transmission of restricted data generally requires Google's security assessment unless an exemption applies. Follow the [scope classification](https://developers.google.com/workspace/gmail/api/auth/scopes), [verification guidance](https://support.google.com/cloud/answer/13463073), and [Google API Services User Data Policy](https://developers.google.com/terms/api-services-user-data-policy). Configure verified domains, consent/help/privacy materials, a demonstrable use case and any assessment before opening access. External projects in testing mode use listed test users and generally have seven-day refresh tokens for this scope. A synthetic test is not approval or a live-Gmail verification. Keep Gmail off in public deployments until clearance; keep assessment-related costs out of the Free hosting assumption.
4. Provision and store the existing AES keyring separately from the database backups. For a new installation generate a key once in a trusted secret manager using the [AES-GCM guide](AES_GCM.md). For an existing database, retain the encryption provider, original key bytes and old key IDs until all referenced ciphertext is migrated, expired, or revoked. A different AES keyring or switching from Cloud KMS cannot decrypt existing tokens. Do not regenerate keys on restart. Keep the JWT key stable as well; replacing it invalidates app sessions and in-flight Gmail PKCE attempts.
5. After authorized verification, enable OAuth and the import gate independently as appropriate. Check connect, session restoration, owner isolation, a bounded import, and disconnect on Android and Angular using authorized test accounts. Disconnect disables local token use; if Google revocation is temporarily unavailable, the app reports `revocation_pending` and can retry disconnect. Remove access in the Google Account if necessary; do not log credentials, proofs, authorization codes, or message content.

## 6. Verify, troubleshoot, and roll back

- [ ] Confirm the expected release commit, Render Free plan, selected provider/database and roles, and migrations at head.
- [ ] Build locally with `docker build -t finance-backend:check ./backend` from the monorepo root. This needs no PostgreSQL or secrets. Run it with a disposable configured database for an end-to-end container smoke test.
- [ ] Request `https://<render-service>.onrender.com/health` (200) and separately `/health/db` (200 after Neon wakes). Repeat the first request after idle and measure latency; health does not confirm schema or OAuth readiness.
- [ ] With a synthetic user, test register/login, an authenticated ledger read/write, refresh/logout, and Android HTTPS connectivity. Verify Angular Session restore and check that unlisted origins are rejected.
- [ ] If Gmail is authorized for the environment, check the exact redirect, browser return on both clients, encrypted link, resume of a bounded batch, and successful revocation. Otherwise verify feature flags stay off.
- [ ] Confirm logs and images contain no secrets or real financial/test data. Record the current release and a tested restore point or backup.

| Symptom | Check first |
| --- | --- |
| Render port scan fails or Docker health is red | Confirm `backend` root, Dockerfile/context selections, no command override, and startup validation logs. Liveness is `/health`, not a DB probe. |
| DB is unreachable or a migration is denied | Check target branch, host, role and grants, URL encoding, certificate trust, and connection limits. Use the direct endpoint for migrations. Check readiness again after compute wakes; don't lower TLS verification. |
| Browser refresh fails or returns HTML | Check proxy rule order, matching frontend origin, no API cache, preservation of `Set-Cookie`, and the browser's HTTPS URL. CORS alone is not a fix. |
| Gmail redirect mismatch or stale authorization | Compare the exact three deployed URLs and the registered Google redirect, verify the App Link and SPA fallback, and start a new authorization attempt if state expired. Check retained encryption keys before retrying a failed decryption. |

**Free-tier limits:** Render Free can sleep after inactivity and Neon can independently suspend compute. The first API request or Google callback can be slow or time out. If a Gmail authorization attempt expires or its state was already consumed, start a fresh attempt. In-flight DB transactions are not replayed. When a request times out, check its durable result first; reuse the original idempotency key or batch ID where the API supports it. The API has a small per-process connection pool with pre-ping and bounded waits; these mitigate stale connections but do not prevent interruptions. Do not use a keep-awake loop. Files written to the Render instance are ephemeral. Gmail work advances in client-driven, checkpointed slices and may need explicit resumption after a deploy or network interruption. The optional worker only continues user-started batches while the process is running; it is not a continuous scheduler. Recurring reminders and Android synchronization remain client/foreground-driven or device-scheduled according to existing behavior; Free hosting does not guarantee their timing. Check current [Render Free limits](https://render.com/docs/free), [Docker settings](https://render.com/docs/docker), and [Neon pooling](https://neon.com/docs/connect/connection-pooling) before rollout.

**Rollback:** Stop further deploys; confirm whether code, config, or schema is at fault. If the schema is still compatible, manually redeploy the last known-good Git revision (or use Render rollback if available); restore the matching environment without replacing JWT or encryption keys. A code rollback does **not** roll back the database. For a schema/data issue, stop application writes and verify the restore window or encrypted logical backup. Restore to a separate Neon recovery branch/database where your plan allows it, validate the schema, counts and token decryption in a controlled environment, then explicitly switch the app DSN. Document any recovery-point data loss. Do not issue a blind Alembic downgrade, reset or destructive restore against the live database.
