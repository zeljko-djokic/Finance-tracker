# Noēsis Finance — Android prototype
Native Java Android app, API 26+, no network permission or external runtime libraries. Separate manual RSD/EUR ledgers, opening balance, income and expenses, reserve/obligations, savings target, runway, action centre, CSV export. No sample data.

## Build
Install Android Studio with SDK 35 and JDK 17. Open this directory, sync Gradle 8.9 and run on a device or choose Build APK. Alternatively push the source to a private GitHub repository and run the included Build Android APK workflow; download the debug artifact. A debug APK is for testing, not production. Keep signing keys outside Git. 

## Limitations
Source prototype, not compiled or device-tested in the authoring environment. Local app-private SharedPreferences are not independently encrypted; Android device encryption is not a substitute for app-level encryption. Do not enter real financial data until encryption, authentication, backup/restore, database migration and tests are implemented. CSV exports are plaintext and are not a full backup. No automatic bank/Gmail/wallet imports, AI, server sync, transfer handling or reconciliation yet. Opening balance must be taken immediately before the first recorded transaction; no currency conversion. Guardrail inputs require manual updates. Savings target is stored but not tracked against contributions. No background tasks. 

Next: encrypted durable database and tested restoration, statement import with duplicate detection and review, then authorized email integrations and Noēsis summaries. Preserve management-by-exception; avoid adding unrelated features.
