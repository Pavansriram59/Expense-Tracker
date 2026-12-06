# Artifacts

- [Backend CI](../../.github/workflows/backend-ci.yml) records lint, dependency audit, migrations, and tests on GitHub Actions.
- [Test results](TEST_RESULTS.md) records the checks executed in the Cloud session.

[Ingestion contract tests](../../backend/tests/test_ingestion.py) exercise structured source adapters, authenticated manual submission and PostgreSQL persistence using synthetic facts. [Manual API](../../docs/API_CONTRACT.md) documents the runnable entry point.
