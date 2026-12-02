# Executed checks — 0.3.0, 2026-12-02

| Check | Actual result |
|---|---|
| Local Build.ps1 -Offline | Successful, 58 seconds; debug app and test APKs assembled |
| JVM financial engine | 19 passed |
| JVM import/backup | 14 passed |
| JVM planning/budgets/goals/alerts | 16 passed |
| JVM receipt/Gmail discovery | 13 passed |
| Total JVM | 62 passed, zero failures/errors |
| Android lint | No issues found |
| Full Android instrumentation | 12 passed, 121.739 seconds, authorized API 30 Android TV |
| Real bundled OCR on synthetic bitmap | Passed; explicit total RSD 1200,00 recovered despite OCR decimal whitespace; no cloud |
| Actual local Android notification posting | Passed; private/public content and deduplication checked; synthetic notification removed |
| Phone-width layout measurement | Five screens, both themes, 360/390/412dp; 390dp with font scale 1.4; navigation touch targets checked |
| Signature | Valid APK v2; same existing local debug certificate |
| Package | com.noesis.finance; versionCode 3 / versionName 0.3.0; minSdk 26, targetSdk 35 |
| APK SHA-256 | d116bc99230c3fc20c893095ea957cb53fffc0af4b109486945523a17eeb3745 |
| APK bytes | 50,775,951; bundled OCR/Google dependencies increase size |
| Hosted baseline CI | Success at 4146303, run 46770228213 |
| Hosted 0.3.0 CI | Success for 8bf80a5; run 46850212735; APK and validation artifacts uploaded |
| Live Gmail / Cloud OAuth setup | Not executed; user has not configured Cloud project/client |
| Positive secure-phone unlock | Not executed; no secure phone available |
| Broad lifecycle/process-death/storage-exhaustion matrix | Still required |

The initial full device run failed one OCR test because ML Kit inserted a space after the decimal comma. Actual recognized synthetic text was inspected; a narrow two-fraction-digit spacing normalization and regression test were added. Final full rerun passed all 12. A separate low-threshold budget alert regression prevents repeated warnings below 80% when a custom warning is lower.

Storage tests use isolated directories/key aliases; encryption tests on the TV use test keys. Production authenticated-key refusal without secure credentials passes. In-memory synthetic UI injection is not an authentication bypass in the shipped app and does not prove phone unlock. Real financial records/mailboxes were not accessed. Existing installed ledger data was not cleared.

Raw copied evidence accompanies the release in outputs/validation/v0.3.0. Screenshots accompany outputs/previews/v0.3.0 and contain synthetic figures only. Hosted CI executes JVM tests/lint/build and compiles instrumentation; it does not run these connected-device tests.
