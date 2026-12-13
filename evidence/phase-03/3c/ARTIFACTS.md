# Artifacts — Phase 3C

| Artifact | Verified detail |
| --- | --- |
| Debug APK | `android/app/build/outputs/apk/debug/app-debug.apk` |
| File size | 30,567,262 bytes |
| APK SHA-256 | `e07f4e4124d2a0818ad6e163a5e8a97510c0ac27a62389abd17d1da9e28359de` |
| Checksum file | `android/app/build/outputs/apk/debug/app-debug.apk.sha256` |
| Signature | `apksigner verify --verbose --print-certs` passed; one Android Debug signer; APK Signature Scheme v2 |
| Release build | `android/app/build/outputs/apk/release/app-release-unsigned.apk`; not a distribution artifact |

APK files and the checksum sidecar remain in ignored build output and are not committed. No runtime screenshot or recording was captured. See [test results](TEST_RESULTS.md) for local log names and checks.
