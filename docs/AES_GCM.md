# Default AES-256-GCM credential encryption

AES-256-GCM is the backend default when `ENCRYPTION_PROVIDER` is unset. Google Cloud KMS remains available by explicitly setting `ENCRYPTION_PROVIDER=google_cloud_kms`. Both use the existing asynchronous encryption interface; the HTTP and background worker factories read the same application configuration. Gmail OAuth, the public APIs, client applications and PostgreSQL column types are unchanged. Before upgrading a deployment with existing Cloud KMS ciphertext, pin its original provider in the runtime environment and follow the compatibility guide below.

## Configuration and storage

Inject the following variables. The example uses placeholders; each actual key must decode to exactly 32 random bytes.

```dotenv
ENCRYPTION_PROVIDER=aes_gcm
AES_GCM_ACTIVE_KEY_ID=local-v1
AES_GCM_KEYS_JSON={"local-v1":"<base64-encoded-32-byte-key>"}
```

Key IDs are case-sensitive, immutable identifiers of 1–64 ASCII letters, digits, dots, underscores or hyphens. The keyring must be a nonempty JSON object with unique IDs and standard padded Base64 values. The active ID must exist. With Gmail OAuth enabled, missing or invalid selected-provider settings fail application startup with sanitized errors. When Gmail OAuth is disabled, ordinary application authentication can start without a keyring. Startup never generates a key; attempting to use AES encryption without a valid configured keyring fails closed. Google OAuth client credentials and HTTPS return URLs are still required.

Each access token, refresh token or callback code is encrypted with AES-256-GCM and a fresh cryptographically random 12-byte nonce. The stored ASCII format is `aes-gcm:v1:<key-id>:<base64(nonce || ciphertext-and-tag)>`. The authentication tag is 16 bytes. Additional authenticated data is a compact UTF-8 JSON array of strings `["aes-gcm","v1","<key-id>","<binding>"]`, serialized without spaces. The unchanged binding identifies the record and purpose, such as `email:gmail:<record UUID>:refresh`. Altering it, swapping key IDs, corrupting bytes, or selecting an incompatible provider fails decryption with the existing `PROVIDER_UNAVAILABLE` error. Keys and provider credentials stay on the backend.

AES-GCM removes per-operation Cloud KMS calls and access to its API. The application must now hold key material in memory, so the operator is responsible for secret storage, access control, rotation and recovery. Managed KMS retains key material inside the managed service and offers centralized key access controls. Keep cryptographically fresh keys and rotate before nonce-use limits become material across all instances.

## Windows PowerShell local setup

Use a fresh disposable database for first-time testing. For example, create the local database `finance_aes_test` owned by your existing backend database role in pgAdmin, or use PostgreSQL's command-line tool with your actual local administrator and role names:

```powershell
$pgBin = 'C:\Program Files\PostgreSQL\18\bin'
& "$pgBin\createdb.exe" -h 127.0.0.1 -p 5432 -U postgres -O finance_local finance_aes_test
```

Choose the actual local PostgreSQL port. Configure the existing local database host, role and password in `backend/.env`. Ensure `DATABASE_URL` is unset there, as it takes precedence over the separate database settings. Leave Gmail provider flags disabled for development unless live provider authorization has been cleared. Mocks exercise OAuth without accessing real mailboxes.

From the repo root, generate the keyring once for the fresh database and retain it in a DPAPI-protected Windows file outside source control. This uses the current Windows account and machine for decryption. It never prints the key or places a literal key in PowerShell history. The explicit provider setting in these commands also overrides any older `.env` selection of Cloud KMS.

```powershell
$keyringPath = Join-Path $env:LOCALAPPDATA 'FinanceTracker\aes-gcm-keyring.dpapi'
if (Test-Path -LiteralPath $keyringPath) {
    throw 'An existing keyring is present. Load it using the next block.'
}

$keyBytes = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
try {
    $rng.GetBytes($keyBytes)
    $env:ENCRYPTION_PROVIDER = 'aes_gcm'
    $env:AES_GCM_ACTIVE_KEY_ID = 'local-v1'
    $env:AES_GCM_KEYS_JSON = @{ 'local-v1' = [Convert]::ToBase64String($keyBytes) } | ConvertTo-Json -Compress
    New-Item -ItemType Directory -Path (Split-Path -Parent $keyringPath) -Force | Out-Null
    $env:AES_GCM_KEYS_JSON | ConvertTo-SecureString -AsPlainText -Force | ConvertFrom-SecureString | Set-Content -LiteralPath $keyringPath
} finally {
    $rng.Dispose()
    [Array]::Clear($keyBytes, 0, $keyBytes.Length)
}
```

For subsequent PowerShell sessions, load the existing keyring. Never create a replacement key for a database that already depends on the original. The following restores the initial active ID; after rotation, use the actual selected ID.

```powershell
$keyringPath = Join-Path $env:LOCALAPPDATA 'FinanceTracker\aes-gcm-keyring.dpapi'
$protected = ConvertTo-SecureString -String ((Get-Content -LiteralPath $keyringPath -Raw).Trim())
$env:ENCRYPTION_PROVIDER = 'aes_gcm'
$env:AES_GCM_ACTIVE_KEY_ID = 'local-v1'
$env:AES_GCM_KEYS_JSON = [System.Net.NetworkCredential]::new('', $protected).Password
```

Retain the keyring in an approved, access-controlled secret store if you need portable recovery or backups. The DPAPI file alone is tied to your Windows credentials and machine. Keep key material outside Git and container images.

In the same PowerShell session, run these commands from the repository root:

```powershell
cd backend
$env:POSTGRES_DB = 'finance_aes_test'
$env:DATABASE_URL = ''
.\.venv\Scripts\python.exe -m alembic upgrade head
.\.venv\Scripts\python.exe -c "from app.core.config import get_settings; from app.core.encryption.dependencies import build_encryption_provider; print(type(build_encryption_provider(get_settings())).__name__)"
.\.venv\Scripts\python.exe -m uvicorn app.main:app --reload --port 8000
```

The verification command should print `AESGCMProvider` only. Configure authorized Google OAuth and HTTPS redirects before enabling actual Gmail authorization. Normal application login and the mocked tests do not require Cloud KMS, ADC or live Google credentials. New terminals and restarted containers must receive the retained keyring.

## Deployment and rotation

Store the keyring JSON in Google Secret Manager or the hosting platform's runtime secret store. For Cloud Run, create a dedicated secret, add a separate production keyring through the approved secret-management process, and pin a specific version at deployment. For example, with the production keyring securely loaded into the current management process as `AES_GCM_KEYS_JSON`, replace these placeholders:

```powershell
gcloud services enable secretmanager.googleapis.com --project=PROJECT_ID
gcloud secrets create finance-aes-keyring --replication-policy=automatic --project=PROJECT_ID
$env:AES_GCM_KEYS_JSON | gcloud secrets versions add finance-aes-keyring --data-file=- --project=PROJECT_ID
gcloud secrets add-iam-policy-binding finance-aes-keyring --project=PROJECT_ID --member="serviceAccount:BACKEND_SERVICE_ACCOUNT" --role=roles/secretmanager.secretAccessor
gcloud run services update SERVICE --project=PROJECT_ID --region=REGION --service-account=BACKEND_SERVICE_ACCOUNT --update-env-vars=ENCRYPTION_PROVIDER=aes_gcm,AES_GCM_ACTIVE_KEY_ID=production-v1 --update-secrets=AES_GCM_KEYS_JSON=finance-aes-keyring:1
```

Use the actual version number returned by Secret Manager and active key ID. The secret upload reads the keyring from standard input instead of recording its value in the command. Apply equivalent settings to all workers. Grant Secret Accessor on the specific secret only. Cloud Run resolves environment secrets at instance startup; the application requires neither a Secret Manager SDK nor Cloud KMS access for AES operation. [Cloud Run secret configuration](https://cloud.google.com/run/docs/configuring/services/secrets)

Rotate keys in two deployment steps:

1. Deploy a keyring with the existing key and one newly generated 32-byte key under a new ID. Leave the old ID active.
2. Verify that all API and worker instances can decrypt retained values with both keys.
3. Switch the active key ID to the new ID and deploy consistently.
4. Verify new ciphertext uses the new ID and earlier ciphertext still decrypts.
5. Retain old keys while any ciphertext or recovery backup depends on them. Do not reuse IDs for different keys.

Removing a key produces a safe decryption failure for retained ciphertext using that ID. It does not rewrite records or fall back to plaintext.

For local rotation, load the existing DPAPI keyring, add a fresh 32-byte key under a new ID, and persist the expanded keyring with the same DPAPI protection. Back up the protected original, restart with the old active ID, and verify existing credentials remain readable. Then set the new active ID in the PowerShell session and update the ID used by the subsequent-session setup. For deployment, use a new pinned Secret Manager version for the expanded keyring, roll it out to every API and worker before switching the active ID, and retain earlier keys for stored ciphertext and recovery backups.

## Existing Cloud KMS credentials

Provider ciphertexts are incompatible. Before rolling out the AES default to a deployment using Cloud KMS (including a deployment that relied on the previous implicit default), set `ENCRYPTION_PROVIDER=google_cloud_kms` and retain its original key configuration on every API and worker. Do not select AES-GCM for that database until a controlled transition is complete. Run the existing read-only audit against the intended deployment database while Gmail authorization is disabled in the audit process:

```powershell
$env:GMAIL_OAUTH_ENABLED = 'false'
python -m scripts.migrate_aws_kms
```

The report counts legacy AWS, Google, AES and unknown formats; it contains no token data. The AWS migration is solely an AWS-to-Google path and refuses AES data or an AES target. If the inventory is unavailable, retain the existing provider and keys until it can be verified.

### Controlled disconnect and reconnect

Keep the original provider and keys available. Pause new connections and imports, back up encrypted data, and use the existing authenticated disconnect and retry endpoints for each affected connection while the old provider is active. Verify revocation results and that no retained ciphertext (including outstanding OAuth flows) still depends on the old provider; allow the existing flow lifecycle to finish or invalidate attempts through the connection API. Audit again before enabling AES-GCM, then obtain new consent for affected accounts.

### Proposed Cloud KMS-to-AES migration

If a connection must retain its current grant, a separately reviewed maintenance procedure could preserve that grant:

1. Inventory the affected fields and confirm the original Cloud KMS CryptoKey. Prepare the new AES keyring through the deployment's secret-management process. Test on disposable data and obtain explicit approval before any production credential migration.
2. Stop API and worker writes, take an encrypted backup, and retain the original Cloud KMS key, its decrypt permission, and the new AES keyring.
3. Under a record lock and transaction, derive each existing record-and-purpose binding and authenticate/decrypt its Cloud KMS ciphertext. Encrypt the recovered value with the AES provider using the same binding and its active key ID. Verify AES decryption returns the original value before replacing any ciphertext for that record; rollback on any failure. Never emit decrypted credentials.
4. Make reruns resumable: verify already migrated AES fields with the retained keyring, reject unexpected versions, and inventory counts without logging token values or ciphertext.
5. Confirm no dependent Google, legacy AWS or unknown ciphertext remains and verify the converted values before starting API and workers with the AES selection and compatible keyrings. Validate refresh and disconnect with approved test credentials.

This enhancement does not execute or implement the production conversion. Keep both providers' original keys and encrypted backups available. During a paused cutover, restore the encrypted backup and previous provider configuration if rollback is required. After writers resume, a separately approved recovery or reverse conversion must preserve subsequent changes.
