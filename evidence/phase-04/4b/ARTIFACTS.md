# Artifacts — Phase 4B

- [PostgreSQL migration](../../../backend/alembic/versions/0008_transaction_ledger.py) and [Room v3 schema](../../../android/app/schemas/com.financetracker.data.local.FinanceDatabase/3.json).
- [Backend ledger and concurrency tests](../../../backend/tests/test_transactions.py), [Android ledger rule tests](../../../android/app/src/test/java/com/financetracker/domain/transactions/LedgerRulesTest.kt), and [Android ViewModel lifecycle tests](../../../android/app/src/test/java/com/financetracker/presentation/transactions/LedgerViewModelTest.kt).
- Local Gradle logs in `android/.gradle/phase3a-toolchain/`; see [validation](TEST_RESULTS.md). No device recording, screenshots, CI run, or release publication.
