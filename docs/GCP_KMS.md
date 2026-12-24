# Google Cloud KMS for Gmail credentials

The backend encrypts Google access tokens, refresh tokens and transient callback codes through the asynchronous `EncryptionProvider` contract. HTTP dependencies and the background Gmail worker resolve the same configured provider. The Google client uses ADC and is created lazily. Tests replace the interface or mock KMS RPCs.

Cloud KMS is an optional provider; [AES-256-GCM](AES_GCM.md) is now the default. Set `ENCRYPTION_PROVIDER=google_cloud_kms` explicitly on every API and worker that uses Cloud KMS, including installations that relied on the previous default. Existing Cloud KMS data requires the original key and provider selection until a controlled transition has completed.

## Provision a software symmetric key

Enable billing and install the Google Cloud CLI. Run these commands as an authorized administrator, replacing placeholders:

```powershell
gcloud services enable cloudkms.googleapis.com --project=PROJECT_ID
gcloud kms keyrings create RING_NAME --location=LOCATION --project=PROJECT_ID
gcloud kms keys create KEY_NAME --location=LOCATION --keyring=RING_NAME --purpose=encryption --protection-level=software --rotation-period=90d --project=PROJECT_ID
gcloud kms keys add-iam-policy-binding KEY_NAME --location=LOCATION --keyring=RING_NAME --project=PROJECT_ID --member="user:DEVELOPER_EMAIL" --role=roles/cloudkms.cryptoKeyEncrypterDecrypter
gcloud kms keys add-iam-policy-binding KEY_NAME --location=LOCATION --keyring=RING_NAME --project=PROJECT_ID --member="serviceAccount:BACKEND_SERVICE_ACCOUNT" --role=roles/cloudkms.cryptoKeyEncrypterDecrypter
```

Grant encryption/decryption on the specific CryptoKey. Use a separate administrator for key provisioning and rotation. For local development run `gcloud auth application-default login` and, if needed, `gcloud auth application-default set-quota-project PROJECT_ID`. Production uses an attached service account or Workload Identity Federation with ADC. Credentials belong outside the repo.

In `backend/.env`, set:

```dotenv
ENCRYPTION_PROVIDER=google_cloud_kms
GCP_KMS_KEY_NAME=projects/PROJECT_ID/locations/LOCATION/keyRings/RING_NAME/cryptoKeys/KEY_NAME
```

Keep the existing Google OAuth client configuration and release gates. Gmail remains an independent optional grant; enabling Cloud KMS alone does not enable Gmail imports.

## Ciphertext and rotation

The existing PostgreSQL binary columns contain ASCII `gcp-kms:v1:` followed by base64-encoded Cloud KMS ciphertext. The record identifier and purpose (`email:<provider>:<record UUID>:access|refresh|code`) are sent as additional authenticated data on both operations. The provider verifies CRC32C checksums on RPC messages and fails closed on corruption or cloud errors. The software key allows up to 64 KiB plaintext and 64 KiB associated data; HSM keys have a smaller combined limit. Existing OAuth values are bounded at 3,072 bytes. Direct encryption is sufficient.

New encryption uses the key's primary version. Keep previous versions enabled so Cloud KMS can decrypt existing data under the same CryptoKey. Schedule rotation on that key, monitor version use, and only retire a version after verifying that no dependent ciphertext or recovery backup requires it. A different CryptoKey requires explicit re-encryption before changing the configured name. [Cloud KMS rotation](https://cloud.google.com/kms/docs/rotate-key) · [Encrypt API limits](https://cloud.google.com/kms/docs/reference/rest/v1/projects.locations.keyRings.cryptoKeys/encrypt)

## AWS cutover and recovery

Run the following from `backend/` using the actual deployment database config. The default mode reads ciphertext formats and prints only aggregate counts. It never invokes AWS or mutates rows.

```powershell
$env:GMAIL_OAUTH_ENABLED = 'false'
python -m scripts.migrate_aws_kms
```

If any legacy fields exist, plan a maintenance window, stop API and background workers, and take a secure encrypted database backup. Keep the original AWS KMS key and the old release available. Provision ADC and the new key, and install the separately pinned migration-only dependencies in the maintenance environment:

```powershell
python -m pip install -r requirements-aws-migration.lock
$env:ENCRYPTION_PROVIDER = 'google_cloud_kms'
python -m scripts.migrate_aws_kms --apply --aws-key-arn "ORIGINAL_AWS_KMS_KEY_ARN"
python -m scripts.migrate_aws_kms
```

Authorize execution explicitly after reviewing the audit, database target and backup. The maintenance identity needs AWS `kms:Decrypt` on the original key and the new Cloud KMS key's encrypt/decrypt role. Untagged AWS blobs are decrypted with the original record-specific encryption context. The script verifies the Google-encrypted plaintext round trip before committing each record. A failure leaves the current record unchanged; reruns recognize and verify converted fields. Confirm zero legacy and unknown fields before starting the new release. Logs include aggregate counts and commit progress only.

The audit also reports AES-GCM fields separately. The AWS migration's apply mode requires `ENCRYPTION_PROVIDER=google_cloud_kms` and refuses a database containing AES-GCM or unknown-version fields. It never converts AES-GCM data.

For rollback during cutover, keep writers stopped and restore the encrypted pre-cutover backup with the old AWS-enabled release and configuration. If writes have resumed, plan a separate reverse migration or data recovery to preserve subsequent changes before restoring. Keep both keys and backups available until the cutover has been validated. Remove optional AWS migration tooling only after all affected deployments and recovery plans are verified.

## Troubleshooting and tests

- Missing ADC or permission failures return the existing sanitized `PROVIDER_UNAVAILABLE` error. Check ADC setup, key name, IAM binding and Cloud KMS API activation.
- Verify network access, software symmetric key purpose and enabled key versions. Never put token values in diagnostic logs.
- Untagged legacy or incompatible ciphertext fails closed. Audit and migrate it before running the new release.
- A revocation failure retains the encrypted refresh credential for retry, as before.

The optional live test uses synthetic plaintext. Set `TEST_GCP_KMS_KEY_NAME` to an authorized test key and run `pytest -q tests/test_encryption.py`. Normal test runs skip the live check. [ADC](https://cloud.google.com/docs/authentication/provide-credentials-adc) · [Cloud KMS create keys](https://cloud.google.com/kms/docs/create-encryption-keys)
