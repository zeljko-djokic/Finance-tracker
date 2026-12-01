# Noēsis Finance

Offline native Android financial ledger, RSD/EUR, API 26+. Version 0.2.0 is a **debug evaluation milestone**, not a production release or the completed autonomous system. No real financial records were used during development. The old 0.1.0 baseline APK has unencrypted storage and must not be used for financial data.

## Available now

- Multiple bank, cash, savings and card accounts; exact integer minor units; income, expenses, refunds, reimbursements, adjustments and same-currency transfers.
- AES-256-GCM local storage with device-authenticated Android Keystore keys, atomic writes, validation and saved-byte checks; encrypted portable backup/restore with fresh device-key recovery.
- Overview, Ledger, Actions, Future and Noēsis; system light/dark theme, hidden amounts by default, adaptive icon and configurable 1/2/5-minute automatic locking.
- Safe-to-spend reservations, data freshness, monthly cash flow, emergency-reserve goal, basic runway, constant-flow scenarios and purchase-affordability check. EUR net-income goal starts at an editable €2,000; this is a planning target, never fabricated income.
- Reviewed CSV imports with stable source identifiers/content fingerprints, repeated-import protection, similar-purchase warnings and reversible learned merchant categories. Plaintext transaction export is separate from full encrypted backup.

## Install on a phone

1. Copy `Noesis-Finance-v0.2.0-debug.apk` from the release output to the phone.
2. Open it in the phone's Files app. If Android asks, allow installation from that Files app, then install. No Android Studio is needed.
3. Ensure the phone has a secure PIN, password or pattern. Open Noēsis Finance and authenticate. Android 11+ can use supported strong biometrics; Android 8–10 uses device credentials.
4. In Ledger, add an account with its balance immediately before the first transaction date. Use separate RSD/EUR accounts. Do not count both a debit card and its underlying bank balance.
5. In Future, set protected reserve, other committed savings, unpaid obligations and unposted pending expenses. Reserve each amount once, then confirm completeness. Add manual transactions or import the supported CSV profile.
6. Before relying on the app, use synthetic records to create a backup, make a small change and restore the backup. Keep a strong unique backup password safely outside the phone.

The current connected test device is an Android TV, not a secure phone. Storage/backup/integrity tests passed there. Positive PIN/biometric unlock and complete real-phone workflows remain to be tested. Use synthetic data until that validation is completed. The isolated phone emulator could not boot on this PC without a working hypervisor; no Windows hypervisor settings were changed.

For an already authorized test phone:

```powershell
adb devices -l
adb -s PHONE_SERIAL install -r Noesis-Finance-v0.2.0-debug.apk
adb -s PHONE_SERIAL shell am start -W -n com.noesis.finance/.MainActivity
```

Use `-r` for updates signed by the same key. Do not uninstall an existing data-bearing installation to resolve a signature mismatch. A debug APK produced on a different machine or CI may use a different key; export and verify a portable backup before changing signing identity.

## Build locally

Installed command-line resources are under `Documents/Codex/Local Assistant/Android`: `jdk-17`, `finance-sdk` and `finance-gradle-cache`. They do not require Android Studio or permanent global environment changes.

```powershell
powershell -ExecutionPolicy Bypass -File .\Build.ps1
# After dependencies are cached:
powershell -ExecutionPolicy Bypass -File .\Build.ps1 -Offline
```

On another Windows computer, pass `-JavaHome` and `-SdkRoot` for existing JDK 17 and Android SDK directories. Build.ps1 generates ignored local.properties. Gradle 8.9 is pinned by the checked-in wrapper and SHA-256. AGP 8.7.3 uses platform/build-tools 35.0.0. The SDK metadata-version warning from the older baseline AGP/newer command-line tools is known; it does not prevent the verified build.

Direct command-line equivalent after setting JAVA_HOME, SDK and local.properties:

```powershell
.\gradlew.bat --no-daemon testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
adb -s TEST_SERIAL install -r app\build\outputs\apk\debug\app-debug.apk
adb -s TEST_SERIAL install -r app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk
adb -s TEST_SERIAL shell am instrument -w -r com.noesis.finance.test/androidx.test.runner.AndroidJUnitRunner
```

Only run instrumentation against an authorized test device. It uses synthetic data and a separate key namespace/directory. Synthetic UI preview instrumentation injects in-memory data; it does not prove successful authentication. CI compiles instrumentation but has no connected phone; it executes JVM tests and lint and uploads a debug APK and reports.

## Recovery and limits

If a ledger cannot be decrypted or validated, editing is blocked and the original file is preserved. After device authentication, restore a validated portable encrypted backup through the recovery control. Device keys cannot be recovered after uninstall/device replacement; portable backups use a separate password. Wrong passwords, tampering and unsupported schemas fail closed. Restoration replaces all current records after confirmation, rather than merging them.

Original prototype SharedPreferences records are detected and blocked; a reviewed migration is still pending. Do not clear a legacy installation to proceed. There is no claimed successful legacy migration.

Accounts and reservations are manually confirmed, and confirmation becomes stale after seven days. The app cannot identify every missing transaction. Forecasts exclude unmodeled expenses and are not purchasing guarantees. Snapshot limits are 16 MiB / 20,000 transactions; no automatic multi-device synchronization exists.

Teaching payment packages, invoices, multi-source reconciliation/undo, bank-specific profiles, PDF/XLSX/OCR, subscriptions, robust career scenarios, Gmail, Wallet, Calendar, Sheets, AI, server pairing, scheduled imports and notifications remain incomplete. No automatic transfers or purchases exist. The 95% administration target has not been achieved or measured.

## Project documents

- [Current status and exact next action](PROJECT_STATUS.md)
- [Architecture](docs/ARCHITECTURE.md)
- [Security and production signing](SECURITY.md)
- [Statement import profile](docs/STATEMENT_IMPORT.md)
- [Integration investigation and contract](docs/INTEGRATIONS.md)
- [Roadmap and phase gaps](docs/ROADMAP.md)
- [Changelog](CHANGELOG.md)
- [Permanent developer instructions](AGENTS.md)

The existing repository was inspected and is public. Private visibility is recommended before storing sensitive configuration. No visibility change, force-push or branch deletion is authorized by this milestone. Source history is retained on `feature/noesis-android`.
