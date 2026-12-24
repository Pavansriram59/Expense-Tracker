# Phase 2C enhancement — AES-256-GCM default

This update makes the existing local authenticated encryption provider the default for the backend Gmail credential store. Installations that require managed Cloud KMS can retain it explicitly. The shared provider abstraction and existing consumer code remain in place.

| Area | Outcome |
| --- | --- |
| Default selection | Settings select AES-GCM when no provider is configured. Explicit Google Cloud KMS still works through the same factory. |
| Keyring and startup | Existing AES keyring validation rejects missing or malformed keys when Gmail is enabled. A subprocess test verifies that the actual app import fails safely with no keyring despite valid Cloud KMS configuration. No automatic key generation or fallback exists. |
| Existing functionality | The prior AES encryption, binding, rotation, and Gmail persistence tests were reused. The PostgreSQL Gmail lifecycle test now omits the provider override to exercise the default. |
| Compatibility | Instructions cover explicit KMS pinning before upgrade, controlled disconnect/reconnect and a proposed authenticated KMS-to-AES maintenance migration. Actual credentials were not migrated. |
| Limitations | The configured loopback PostgreSQL on port 5433 refused the connection. Its ciphertext inventory is **Not verified**. Live provider cutover and deployment remain unverified. |

[AES setup and rotation](../../../../docs/AES_GCM.md) · [Test results](TEST_RESULTS.md) · [Git review](GIT_HISTORY.md)
