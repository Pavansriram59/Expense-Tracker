# Artifacts

| Artifact | Demonstrates |
| --- | --- |
| [Settings](../../../../backend/app/core/config.py) | Default AES choice and selected-provider startup validation |
| [Encryption factory](../../../../backend/app/core/encryption/dependencies.py) | AES and explicit Cloud KMS through a single interface |
| [AES tests](../../../../backend/tests/test_aes_gcm.py) | Default selection, real import failure on absent keys, retained encryption and rotation checks |
| [Gmail tests](../../../../backend/tests/test_email_connections.py) | Default provider through the actual HTTP dependency and disposable database |
| [AES guide](../../../../docs/AES_GCM.md) | Local key retention, Cloud Run secret injection and cutover plan |
| [Validation record](TEST_RESULTS.md) | Local command results and remaining limitations |

Live Gmail, Cloud KMS, production data migration, cloud deployment and hosted CI evidence are not available for this enhancement.
