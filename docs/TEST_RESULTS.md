# Executed checks — 0.5.0

| Check | Actual result |
|---|---|
| Build.ps1 -Offline | Success, 27 seconds; app and instrumentation APKs assembled |
| JVM tests | 74 passed, zero failures/errors: 19 financial, 14 import/backup, 16 planning, 13 discovery, 2 dashboard, 10 review-feed/date/approval |
| Android lint | No issues found |
| Full final device suite | 13 passed, 135.855 seconds, authorized API 30 Android TV |
| Local provider integration | Real synthetic JSON read, encrypted isolated proposal cache, no account entry fields, manual scan-request write/readback; approved accounts remain unchanged |
| Native layouts | 11 screens, 360/390/412dp, both themes; font scale 1.4 at 390dp; four visible tabs and 72dp minimum navigation height; equal capture actions |
| OCR/notification/storage | Bundled synthetic OCR, private actual notification posting, isolated encrypted storage/recovery passed |
| APK signature | Valid v2; same existing local certificate |
| Package | com.noesis.finance; versionCode 5 / versionName 0.5.0; minSdk 26, targetSdk 35 |
| APK SHA-256 | f22ecbaaf3a80c4afd2d3d3f7f9514f256201f9b4b4acbeb61d135223f4133b2 |
| APK size | 47,290,744 bytes |
| Private feed provisioning | Created in user-selected Drive; owner-only metadata and complete uploaded-byte readback verified; no canonical financial entries applied |
| Monthly/on-request AI task | Configured ACTIVE; checks hourly, scans only when monthly/manual work is due; future execution not yet observed |
| Live secure-phone / Drive consent / cloud request round trip | Not executed; required before relying on the system |
| Hosted 0.5 CI | Success for 11b308b; run 46933673750; APK/reports uploaded |

Actual authorized financial source processing and private report validation are separate from synthetic automated tests. Source documents, personal values and private feed/account identifiers are outside Git. Native UI injection and isolated non-authenticated test keys on a TV do not prove successful production biometric authentication. Existing installed user data was not cleared.

The first 0.5 full device run passed 12 tests before final header/navigation refinements and the added provider integration test. The final rebuilt suite passed all 13. Prior 0.4/0.3 checks are historical. CI executes JVM tests/lint/assembly and compiles instrumentation; it does not execute connected-device tests.

The final coverage-explanation refinement was followed by successful rechecks of the two affected native UI/provider tests (27.596 seconds). The full 13-test suite had passed before that copy-only refinement; storage/crypto/model behavior was unchanged.
