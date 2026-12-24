# Artifacts

| Artifact | Demonstrates |
| --- | --- |
| [Encryption tests](../../../../backend/tests/test_encryption.py) | Mocked Google Cloud KMS round trips, context, corruption, configuration, cloud error handling and resumable migration behavior |
| [OAuth tests](../../../../backend/tests/test_email_connections.py) | Injection of test encryption and existing Gmail workflows |
| [Maintenance script](../../../../backend/scripts/migrate_aws_kms.py) | Read-only inventory and explicit per-record conversion |
| [Provisioning and migration guide](../../../../docs/GCP_KMS.md) | Key provisioning, ADC, IAM, rotation, rollback and recovery |
| [Verification record](TEST_RESULTS.md) | Commands/results observed during local checks |

No live cloud captures, deployed database inventory, or CI result are available for this enhancement.
