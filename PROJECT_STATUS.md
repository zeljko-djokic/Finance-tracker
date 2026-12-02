# Noēsis Finance — resumable project status

## Current milestone: 0.3.0 debug evaluation, 2026-12-02

Development continues in the existing public `zeljko-djokic/Finance-tracker` repository on `feature/noesis-android`. Application ID and local signing identity are preserved. Existing Git history/main are retained; no force push or repository visibility change. No real financial records were accessed.

## Implemented in this milestone

Comfortable Home/Accounts/Spending/Goals/Noēsis navigation, shared design tokens, both themes and 48dp controls. Visible Scour Email, Scan Bill and Add Bill. Exact monthly/category budgets, spending drilldown, custom dates, run-rate estimates and private local notifications with quiet hours/deduplication. Actual savings accounts, named account-linked goals, allocation history, deadline/priority/pace and over-allocation validation. Savings are protected once in safe-to-spend.

Bundled offline Latin OCR from camera/gallery and reviewed text/image sharing. Native Google authorization and bounded multi-account Gmail body discovery with stable IDs, evidence review, cancellation/revocation and a concrete setup guide. These are implemented foundations, not full autonomous statement processing. Encrypted schema 1 migrates to 2 while preserving records; encrypted storage/backups/history remain. Session-age checks protect consent/camera returns and stale restore callbacks.

## Verification checkpoint

- Local `Build.ps1 -Offline`: success, 58 seconds; 62 JVM tests passed (19 financial, 14 import/backup, 16 planning, 13 discovery), zero failures/errors.
- Android lint: No issues found. Debug APK and instrumentation APK assembled.
- Final full device suite: 12 passed in 121.739 seconds, including bundled OCR, actual private notification posting, encrypted storage/recovery and synthetic interface/layout checks. The prior OCR decimal-spacing failure was diagnosed from actual synthetic recognized text and corrected with a regression test.
- Phone-width/theme layout tests measure native views at 360/390/412dp including font scale 1.4, with synthetic data. Authorized hardware is API 30 Android TV, not a secure phone.
- Hosted CI baseline commit `4146303adc7a54c331a7a6cb2fd5e8b45c2ca9c7` succeeded: https://github.com/zeljko-djokic/Finance-tracker/actions/runs/46770228213 . Hosted 0.3.0 validation succeeded for implementation commit 8bf80a5fea1ccc8e955f5bced56be2698c8c492f: https://github.com/zeljko-djokic/Finance-tracker/actions/runs/46850212735 . The source is published on feature/noesis-android.

## Environment and continuity

Existing local JDK 17, SDK 35, Gradle cache and ADB installations reused under `Documents/Codex/Local Assistant/Android`. Gradle 8.9 and AGP 8.7.3 retained. No Windows hypervisor/security settings changed. Local debug certificate SHA-256: `b014c89d68de54403266ea22b95d8d5995b5f2fd997504afcc040dcd18c11054`; public SHA-1 is in docs/GMAIL_SETUP.md. CI has a disposable different debug key. Never uninstall a data-bearing app to resolve a signature mismatch.

Automatic approval review previously failed because of a service quota, without executing the test command. A subsequent explicit runtime network grant allowed authorized ADB tests to resume; this was not an unsafe-action finding.

## Required user inputs and remaining limits

User confirmed no Google Cloud project/OAuth registration exists yet and requested setup preparation. docs/GMAIL_SETUP.md now provides package/certificate/scope and exact setup/test steps. No secrets are needed in chat. Live Gmail authorization remains unverified until that configuration and a compatible secure test phone are available.

No secure phone has been available for successful production credential/biometric unlock or complete phone flows. The emulator could not boot without a working hypervisor. Do not represent TV layout measurements or test-key encryption as successful secure-phone authentication.

Remaining: Gmail attachment extraction, durable/background discovery, reconciliation/conflicts/undo, PDF/XLSX/OFX/bank adapters, broader capture, teaching administration, dated obligations/subscriptions, richer scenarios, external AI/provider controls and production validation. Plaintext prototype migration is blocked pending a tested importer. Desktop synchronization/server pairing are excluded. No 95% automation or production-ready claim.

See NEXT_STEPS.md for exact continuation and docs/ROADMAP.md for the complete remaining programme. Release artifacts and final report accompany this source in the task outputs directory.

Delivered APK: Noesis-Finance-v0.3.0-debug.apk, 50,775,951 bytes, SHA-256 d116bc99230c3fc20c893095ea957cb53fffc0af4b109486945523a17eeb3745. Valid v2 signature, same local certificate. Minimum API 26, target 35.
