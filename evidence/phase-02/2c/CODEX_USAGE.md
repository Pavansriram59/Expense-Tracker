# Codex usage

The Phase 2C Codex chat and its tool outputs establish attribution for these activities.

| Stage | Codex action and result |
| --- | --- |
| Planning | Reviewed Phase 2A and 2B, architecture, database, API contract, repository rules, and official Google OAuth and AWS KMS references. Updated the API contract before coding. |
| Test-driven development | Reproduced the missing route in an OpenAPI test, then added tests that exercise Google OAuth through HTTPX mock responses and an AWS SDK stub. [Tests](../../../backend/tests/test_email_connections.py) |
| Implementation | Added provider integration, app-session-bound completion, ciphertext storage, owner-scoped refresh and revocation, and the schema migration. [Flows](../../../backend/app/modules/email_connections/flows.py) · [Service](../../../backend/app/modules/email_connections/service.py) |
| Verification and review | Exercised the full suite and migration round trip on disposable PostgreSQL. Audited dependencies and reviewed the callback replay, revocation, and encryption boundaries. [Test results](TEST_RESULTS.md) |
| Evidence and Git | Applied `codex-evidence-collector` and prepared the `git-commit-push` review. [Git review](GIT_HISTORY.md) |

References checked for protocol, scope, and encryption decisions. [Google server OAuth](https://developers.google.com/identity/protocols/oauth2/web-server) · [Gmail scopes](https://developers.google.com/workspace/gmail/api/auth/scopes) · [AWS KMS encryption context](https://docs.aws.amazon.com/kms/latest/developerguide/encrypt_context.html)
