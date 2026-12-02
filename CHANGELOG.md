# Changelog

## 0.4.0 — 2026-12-02

Automatic system authentication on app entry with a fingerprint retry affordance, replacing the Unlock button. Four main tabs; account management moved to Settings/Home without deleting account data. Equal-size coloured capture actions and direct Google authorization/scan from Scour Email; removed the setup checklist. Added exact-data income/spending trend bars, income-source/category rings and savings-goal allocation rings with text legends and negative-refund handling. The user chose separate daily chat reports, scheduled at 09:00 Belgrade; no chat-to-ledger synchronization or OpenAI key in the app. Android Gmail remains subject to real consent/provider configuration. Extended exact dashboard tests and native phone-width layout checks.
## 0.3.0 — 2026-12-02

Reworked navigation to Home/Accounts/Spending/Goals/Noēsis with shared design tokens, comfortable controls and visible Scour Email/Scan Bill/Add Bill actions. Added exact overall/category monthly budgets, spending drilldown and local private threshold notifications with quiet hours and persistent deduplication. Added actual savings accounts and account-linked named goals with allocation history and no double subtraction. Added camera/gallery bundled Latin OCR and reviewed receipt proposals, including conservative OCR decimal-spacing recovery. Added native Google authorization and bounded multi-account Gmail body discovery/evidence review; Cloud configuration/live verification and attachment extraction remain pending. Migrated encrypted schema 1 to 2 while preserving records; strengthened session checks on capture/consent/restore results. Repaired hosted Linux SDK bootstrap and CI. Expanded financial, discovery, native notification/OCR and phone-width layout checks. Desktop/server work explicitly excluded. Debug evaluation milestone; secure-phone and production validation remain required.
## 0.2.0 — 2026-12-01

Encrypted snapshot ledger with device-bound authenticated keys; explicit encrypted portable restoration and recovery-key rotation; independent exact financial engine; multiple RSD/EUR accounts; same-currency internal transfers, refunds and adjustments; safe-to-spend completeness checks; basic reserve goal, runway, scenarios and affordability; reviewed idempotent CSV imports and learned categories; five-section navigation, system themes, privacy mode, automatic locking and original adaptive icon. Added financial/import/backup unit tests, isolated Android storage/UI tests, reproducible wrapper build, CI validation and persistent development documentation. Evaluation release, not production-ready.

## 0.1.0 baseline — 2026-12-01

Built and launched the unchanged supplied Java prototype. Added Gradle 8.9 wrapper with distribution checksum, source audit, Git checkpoint and baseline APK. Original application had no automated tests and stored unencrypted SharedPreferences; baseline APK must not be used for financial records.
