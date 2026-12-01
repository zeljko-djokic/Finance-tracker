# Noēsis Finance — resumable project status

## Milestone delivered: 0.2.0 debug evaluation

The original Java prototype was audited, built unchanged, installed and launched on an already authorized Android device. Baseline checkpoint: `7fc9e04`. The existing GitHub `main` contained only an AI Studio README; that file and remote history are preserved. Development branch: `feature/noesis-android`. Repository visibility is public and has not been changed. No personal financial records, account credentials or signing keys were committed.

## Implemented

- Independent exact-money/domain engine; multiple RSD/EUR accounts; same-currency transfers excluded from flows; income, expense, refunds, reimbursements and adjustments; original values and edit/delete history.
- Bounded encrypted snapshot persistence, Android Keystore authentication-bound keys, atomic writes/fsync and saved-byte verification. Fail closed on corrupt/unsupported/legacy data; no empty-ledger overwrite after load failure.
- Platform strong-biometric/device-credential gate, secure-device requirement, privacy default, screenshot protection, 1/2/5-minute session expiration and background locking.
- Password-encrypted portable backups, full decrypt/schema validation before replacement confirmation, fresh key generation on restore, recovery after a missing old key. External exports remain user-controlled.
- Five visible primary tabs; system light/dark colors; original adaptive icon; manual onboarding through accounts and guardrails; safe-to-spend completeness/freshness, reserve goal/runway, editable EUR €2,000 income goal, simple forecast horizons and purchase estimate.
- Strict reusable CSV profile; stable source-ID/content fingerprint idempotency and conflict rejection; consolidated similar-purchase review; all-or-nothing persistence; learned merchant mappings with removal; plaintext transaction export.
- Reusable local command-line toolchain, wrapper checksum, Build.ps1, pinned official CI actions, unit/device tests, architecture/security/import/integration documentation and roadmap.

## Actual verification

- Baseline `assembleDebug test`: BUILD SUCCESSFUL, 53 tasks; original test tasks reported NO-SOURCE.
- Clean secure-foundation build: `clean testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest` successful, 72 tasks.
- Final documented `Build.ps1 -Offline`: BUILD SUCCESSFUL, 71 tasks, 21 seconds, using the reusable local JDK/SDK/cache. 33 JVM tests passed (19 financial, 14 import/backup), zero failures/errors. Final Android lint: **No issues found**.
- Full Android instrumentation: **9 tests passed**, 103.518 seconds, authorized API 30 Android TV. Tests cover empty/corrupt/legacy storage, interrupted atomic writes, production-key refusal without secure credentials, portable backup, encrypted save/load/restore/tamper, missing-key recovery and synthetic phone-size UI/lock behavior.
- After UI refinements, the interface test was rebuilt and rerun: **1 test passed**, 4.044 seconds. Checked all five navigation items fit at 360dp width; light/dark synthetic layouts rendered and visually inspected. UI instrumentation injects synthetic in-memory data and does **not** prove successful biometric/PIN unlock.
- Final APK signature verified by apksigner (v2 scheme); package `com.noesis.finance`, versionName `0.2.0`, versionCode `2`, minSdk 26, targetSdk 35. Only USE_BIOMETRIC permission. SHA-256: `2ce2a747c0ed634d383cc9ecd94ee0e0fb70aa3ccb8a9a0ee8cf56f7b23b619a`.
- Final APK installed as an update on the authorized Android test device; final cold launch returned Status ok in 1,572 ms. No real financial data entered. Permanent APK copy: `C:\Noesis\Finance\releases\Noesis-Finance-v0.2.0-debug.apk`.

## Environment and signing

Reusable tools are in `Documents/Codex/Local Assistant/Android`: `jdk-17`, `finance-sdk`, `finance-gradle-cache`; prior ADB installation retained. No Android Studio requirement; no permanent global environment or Windows hypervisor change. Local SDK location is in ignored local.properties. Gradle 8.9 / AGP 8.7.3 / SDK and build-tools 35.0.0 retained to establish the baseline first. Newer SDK metadata causes a known nonfatal XML-version warning with this AGP; plan toolchain upgrades separately.

The local debug key is the existing per-user Android debug key outside Git. Public certificate SHA-256: `b014c89d68de54403266ea22b95d8d5995b5f2fd997504afcc040dcd18c11054`. Keep it for local debug updates; CI uses a separate disposable debug identity. Production signing and key backup procedure are not established. No production-ready claim.

## Decisions and boundaries

Preserve Java/app ID and use a small independently testable deterministic domain rather than an immediate Kotlin/Compose rewrite. AES-GCM whole-document storage is encrypted; this is not ordinary Room/SQLite described as encrypted. Limit: 16 MiB/20,000 transactions/1,000 accounts. Transaction UI shows newest 150; export includes all.

Manual balances and disjoint reservations must be checked against actual accounts. Confirmation expires after seven days. No automatic missing-data detection or monitoring exists. Expected income never enters current safe-to-spend. A 12-month scenario currently uses twelve 30-day model months. Decline unsafe automatic account access or financial execution.

## Blockers and incomplete work

- No secure phone is connected. The Android TV has no secure device credential. Positive credential/biometric unlock, cancellation/re-entry on real phones, document-provider round trips and hardware key invalidation still need testing.
- An isolated Android 35 phone emulator was installed and tried with normal/software acceleration. This PC lacks an Android hypervisor driver; software override stayed offline without boot progress. Test emulator was stopped; no system setting/driver was changed. A working emulator/hypervisor or authorized secure phone is needed for that validation.
- Prototype plaintext records are detected and blocked, but a tested legacy migration is not implemented. Future-schema rejection is tested; no database migration success is claimed.
- Disk-full and process-kill/reboot scenarios need expanded device fault tests; saved-byte checks and interrupted AtomicFile rollback are covered but do not replace those scenarios.
- Later-phase work remains: bank-specific/PDF/XLSX/OCR imports, per-item review and evidence-based reconciliation/undo, full Action lifecycle, students/prepaid packages/payment allocations, invoices/profitability, recurring subscriptions, dated goals/obligations, rich career/forecast scenarios, OAuth, Calendar/Sheets, Noēsis pairing/sync/conflicts, optional AI, background work, localization/accessibility/performance matrix and production security/signing audit. See ROADMAP.md.
- GitHub publication was blocked by automatic approval review before execution. The reviewer requires explicit approval to publish this source/documentation payload to the public repository. Nothing was pushed; main and remote branches remain unchanged. Hosted CI has not run. Do not bypass this rejection using a connector or alternate execution path.

## Exact next action

Obtain explicit permission to publish the reviewed source/documentation archive to the public repository's feature/noesis-android branch, then push and verify hosted CI. Local source/APK/report packaging is complete. Separately, connect an authorized secure Android phone (USB debugging authorization and the user's own biometric/PIN confirmation) and execute the full authentication plus document-picker backup/restore workflow using synthetic data. Resolve device findings before inviting real financial records; then implement tested legacy migration and the next automation phase. Do not mark the mature objective complete.
