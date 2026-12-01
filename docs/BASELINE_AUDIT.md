# Source audit — 2026-12-01

Reviewed every file in the supplied archive: MainActivity.java, AndroidManifest.xml, all three Gradle files, workflow, README and .gitignore. Original archive remains untouched in Downloads. The existing public GitHub main contains only an AI Studio README; preserved in ORIGINAL_REPOSITORY_README.md. Work occurs on a dedicated local branch derived from that history.

## Useful behavior

API 26 native Java UI, manual RSD/EUR ledgers, decimal parsing to integer minor units, UUID entries, calendar dates, opening balances, monthly income/expense, reserve/obligation assumptions, privacy toggle and document-picker CSV export. No fabricated balances or network permission. Backup disabled. CSV text receives basic formula protection.

## Risks and gaps

- SharedPreferences stores all finances in plaintext. No authentication, encrypted backup, restore, schema migrations or modification history.
- A corrupt ledger is replaced in memory with an empty array while a dismissible dialog is displayed; edits could overwrite recoverable data.
- Save/delete mutates memory before checking persistence. Failed saves can appear successful; settings commits are unchecked.
- Aggregate arithmetic can overflow long. Safe-to-spend clamps a deficit to zero, concealing its size.
- Only income and expense exist; no accounts, transfers, refunds, evidence, reconciliation or duplicate checks.
- Manual guardrails have no effective dates/completeness verification. They may include obligations already reflected in balances.
- Four dense navigation buttons, fixed dark colors, no app icon, no Noēsis section, no system theme; text scale/navigation and inset behavior require device checks.
- All logic resides in one Activity. No background work, imports, AI, OAuth, server or receipt integrations.
- Gradle wrapper absent, no automated tests, workflow builds only and does not test or lint. AGP 8.7.3 requires Gradle 8.9 and JDK 17; compile/target SDK 35.
- Debug signing identity defaults to machine configuration and is unsuitable for a stable release process.

## Baseline environment

Reused Temurin JDK 17.0.20.1 and Git bundled with GitHub Desktop. Existing ADB found under Local Assistant/Android. No Android Studio or complete SDK found in inspected conventional installation paths. Downloaded official command-line tools and Gradle to task work/, verified publisher SHA-256 checksums. SDK platform 35 and build-tools 35.0.0 installed locally. No global PATH or persistent environment changes.

Baseline compilation and device results are recorded in PROJECT_STATUS.md after execution. This audit does not imply production readiness.
