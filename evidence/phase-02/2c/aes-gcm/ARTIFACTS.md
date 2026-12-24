# Artifacts

| Artifact | Demonstrates |
| --- | --- |
| [AES implementation](../../../../backend/app/core/encryption/aes_gcm.py) | Authenticated versioned encryption and strict keyring parsing |
| [AES tests](../../../../backend/tests/test_aes_gcm.py) | Tampering rejection, validation, provider isolation, rotation and legacy guard |
| [Gmail tests](../../../../backend/tests/test_email_connections.py) | Real PostgreSQL AES consent, credential persistence, refresh and disconnect with synthetic OAuth |
| [Configuration guide](../../../../docs/AES_GCM.md) | PowerShell, runtime secret injection, provider compatibility and rotation |
| [Validation record](TEST_RESULTS.md) | Observed tool outcomes and coverage limits |

No live Gmail mailbox, live cloud deployment, screenshots or hosted CI results were collected for this enhancement.
