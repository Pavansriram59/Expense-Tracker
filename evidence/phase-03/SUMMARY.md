# Phase 3A — Android Project Foundation

**Status:** Implemented and verified locally; awaiting commit and push approval.

The foundation establishes a buildable Android entry point for the offline-first personal finance tracker described in the [requirements](../../docs/REQUIREMENTS.md). Separation between local persistence, remote transport, and presentation supports later offline use without making the UI depend on a backend. This phase does not demonstrate financial features or claim new product differentiators.

| Acceptance area | Delivered |
| --- | --- |
| Toolchain | Standalone [Android Gradle project](../../android/), wrapper, version catalog, resolved dependency lockfile, JDK 17, min API 28, and compile/target API 36. |
| MVVM and layers | Single app module with `core`, `data`, `domain`, and `presentation` package boundaries. The Hilt ViewModel exposes a read-only StateFlow collected with the Compose lifecycle. |
| Data and network | Room v1 baseline with no financial tables, DAOs, or writes. Retrofit/OkHttp use variant-specific URLs; only the debug app permits cleartext to exact local development hosts. No endpoints are called. |
| App startup and sync | Hilt application and minimal Compose launcher; WorkManager is configured on demand with a Hilt worker factory, without any scheduled jobs. |
| Verification | Debug and unsigned release APKs assembled; four unit tests passed per variant. Debug lint and the headless Android Studio Gradle model check passed. |
| Closeout | Planning, implementation, troubleshooting, verification, documentation, and Git review covered. See [activities](CODEX_USAGE.md), [model decisions](MODEL_DECISIONS.md), [test results](TEST_RESULTS.md), [artifacts](ARTIFACTS.md), and [Git review](GIT_HISTORY.md). |

No financial, SMS, Gmail, or synchronization features were implemented. The Room baseline uses platform SQLite and must not store sensitive data before SQLCipher/Keystore support is implemented and verified. No emulator or device launch, signed release, or public deployment is claimed. Commit and push are awaiting explicit approval. Phase 3B has not started.
