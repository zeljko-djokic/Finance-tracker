# Exact next steps

## Current UI and daily reporting

The current app has four tabs, equal capture actions, automatic system authentication and native exact-data charts. Preserve this user revision. Daily reporting is scheduled separately in this chat and must not be presented as automatic Android ledger synchronization.

## Required external setup

1. Follow docs/GMAIL_SETUP.md to create the Google Cloud project, enable Gmail API, configure testing/test users and register the Android package plus the delivered local certificate SHA-1. Do not send passwords/client secrets/tokens. Setup has not been completed or live verified by the developer.
2. Provide an authorized secure Android test phone with Google Play services. Test positive device credential/biometric unlock, update without data loss, backup/restore, camera/gallery/share flows, Gmail multi-account consent/revocation and Android 13+ notification permission behavior using synthetic financial records.

## Engineering continuation

1. Start with PROJECT_STATUS.md, docs/TEST_RESULTS.md, the actual branch HEAD and latest hosted Actions run. Preserve local signing identity and installed data. Verify existing tests before changing financial behavior.
2. Complete milestone C: durable per-account discovery/progress, attachment download bounds and PDF/image extraction, known-message continuation/history cursors, explicit failure/retry handling and reviewed reconciliation. Start with synthetic MIME fixtures; do not silently convert invoices/payslips into cash entries.
3. Complete milestone D: bank-specific CSV/PDF/XLSX/OFX profiles, multi-source duplicate/conflict evidence and reversible import lifecycle, crop/multi-image/QR capture and explicit receipt validation. Clean up crash-leftover private camera cache files.
4. Extract more controller responsibilities from MainActivity incrementally. Expand lifecycle/session tests for activity recreation and asynchronous imports/restore. Test small-screen accessibility, TalkBack and extreme font settings on real phones.
5. Tighten schema bounds/types for all newer evidence/preference/history collections and test malformed backups. Implement reviewed plaintext-prototype migration without overwriting original records. Test process death/storage exhaustion/key invalidation.
6. Progress through professional-income, obligations/subscriptions, richer scenarios and optional integrations in docs/ROADMAP.md. Keep deterministic arithmetic independent of AI; desktop/server work is outside scope.
7. Production release requires a stable release signing/key-backup procedure, independent security review, broader device matrix and measured performance/automation outcomes. The debug APK is an evaluation milestone.

## Repeatable checks

Run `Build.ps1 -Offline` for cached JVM tests/lint/APKs. On an already authorized test device install both APKs with `adb install -r`, then run `am instrument -w -r com.noesis.finance.test/androidx.test.runner.AndroidJUnitRunner`. Do not clear an installation or substitute a CI signing key. Instrumentation uses synthetic/in-memory fixtures and isolated test storage; it does not prove production unlock on an unsecured TV.
