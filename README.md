# Noēsis Finance — 0.5.0 debug evaluation

Native Android personal finance, RSD/EUR, API 26+. Financial calculations use exact minor units. Local approved records remain encrypted and device-authenticated. Automated tests/screenshots are synthetic; separately user-authorized AI discovery uses private source documents and an owner-only Drive review feed, excluded from source control.

## Discovery-first setup

Tap Scour Email and select the private Noēsis JSON report from Google Drive once. Android's file picker grants access to that report. There is no account-name/opening-balance form in the normal flow: review the discovered account, its statement balance/date and evidence, then approve or link it to an existing account. Unknown balances/dates remain unresolved; they are not invented. A manual offline fallback remains under Settings → History & data.

The companion AI task scans automatically on the 1st and checks for manual scan requests hourly. Scour Email queues a request after connection; Refresh results reads the latest report. The phone refreshes after unlock. Requests are not instant, and the automation/runtime, Drive provider and network must be available. Direct device Gmail API scanning remains an advanced separate connection requiring developer OAuth configuration. The private feed path avoids that requirement in the normal flow. [Contract and limitations](docs/AI_FEED.md).

Dates are detected from source documents, including OCR receipt dates; no fiscal period is selected for scanning. Ambiguous dates still need review. Received-email dates are not silently substituted for transaction dates. Budget/chart month selection remains available only where it is relevant.

## Interface and finance

- Home, Spending, Goals and Noēsis; larger 28sp bottom icons, 72dp navigation targets and consistent Back controls.
- Settings has four simple sections: Connections & discovery, Money & budgets, Privacy & backups, History & data.
- Equal-size coloured Scour Email / Scan Bill / Add Bill actions; both themes, native income/spending and category/source/savings charts with exact text legends.
- Monthly/category budgets, thresholds, quiet hours and private local notifications after recorded changes; actual savings accounts and account-linked goals/history without double subtraction.
- Camera/gallery bundled Latin OCR; reviewed CSV imports/export, categories, refunds, reimbursements and same-currency transfers. No automatic payments.
- Automatic system biometric/credential prompt on entry, fingerprint retry icon, session locking and screenshot protection. Actual successful secure-phone authentication still needs device verification.

## Install and build

Install the locally signed Noesis-Finance-v0.5.0-debug.apk over the previous locally signed version. Preserve the signing key and existing records; do not uninstall to solve a signature mismatch. CI debug APKs use a different disposable certificate.

Use `Build.ps1 -Offline` with cached dependencies, or `Build.ps1` for network resolution. JDK 17 / Gradle 8.9 / AGP 8.7.3 / SDK 35. The script runs JVM tests, lint and app/test APK assembly. See [actual checks](docs/TEST_RESULTS.md), [status](PROJECT_STATUS.md) and [next steps](NEXT_STEPS.md).

## Limits and recovery

This is an evaluation milestone, not a completed autonomous/production product. Private report proposals are untrusted until reviewed. Old statement baselines do not establish current balances or complete recent spending. Partial coverage must not produce reassuring budget/safe-to-spend claims. RSD/EUR remain separate. The store is bounded to 16 MiB and 20,000 transactions. Portable encrypted backup/restore is essential before real use; unsupported/corrupt/legacy records fail closed and preserve the original. Plaintext prototype migration, broad reconciliation, teaching administration and later roadmap features remain unfinished. Desktop/server synchronization is excluded; the user explicitly authorized this private cloud report channel.

[Security](SECURITY.md) · [Architecture](docs/ARCHITECTURE.md) · [Roadmap](docs/ROADMAP.md) · [Gmail advanced setup](docs/GMAIL_SETUP.md) · [Changelog](CHANGELOG.md)
