# Executed checks

Latest local validation: 2026-12-01, version 0.2.0.

| Check | Result |
|---|---|
| Baseline Gradle wrapper and unchanged APK | Success; no original tests existed |
| Clean foundation compile and instrumentation APK | Success |
| Documented local Build.ps1 with offline Gradle | Success, 21 seconds |
| JVM financial suite | 19 passed, 0 failed |
| JVM import/backup suite | 14 passed, 0 failed |
| Android lint | No issues found |
| Android storage/recovery + synthetic UI | 9 passed, 103.518 seconds |
| Refined light/dark UI + five visible tabs | 1 passed, 4.044 seconds |
| APK signature/package/permissions inspection | Valid v2 signature, expected ID/version, biometric permission only |
| APK install/update and cold launch, API 30 TV | Success, 1,572 ms final launch |
| Successful biometric/PIN unlock on secure phone | Not executed: no secure phone available |
| Phone emulator | Blocked: missing hypervisor; attempted software override remained offline |
| Actual plaintext-prototype database migration | Not implemented; detection blocks writes and preserves data |
| Storage exhaustion, abrupt process death, restart matrix | Not yet fully exercised |
| Hosted GitHub Actions | Not run: automatic approval review blocked public source publication before push |

All test records are synthetic. Storage tests use a separate directory and key namespace; file encryption tests explicitly use a non-authenticated test key on the TV. The production constructor always requests authenticated keys; refusal on a device without secure credentials passed. Synthetic UI injection validates rendering and locking behavior, not authentication success. Backup cryptography, restored balances, failed-password/tamper handling, same-source conflict rejection, idempotency, transfer neutrality and data-completeness rules were actually executed.

Machine-local raw build logs are in task work/. User-facing copies of test/lint/signature reports accompany this release under outputs/validation. The source archive omits caches, private configuration and generated signing material.
