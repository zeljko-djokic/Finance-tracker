# Noēsis Finance

Native Android personal finance application, RSD/EUR, API 26+. **0.4.0 is a debug evaluation milestone.** The ledger works offline; optional Scour Email uses Google's Gmail API. Development and screenshots use synthetic records only.

## This update

0.4.0 opens the system biometric/credential prompt automatically on entry and uses a fingerprint retry icon instead of an Unlock button. The three capture buttons have identical dimensions and distinct colours. Home has income/spending trend bars, income-source and category rings; Goals has a savings-allocation ring. Every chart includes exact text amounts and currency. Chat reports are separate from the Android ledger.


- Home, Spending, Goals and Noēsis navigation; account management under Settings and the Home balance; shared design tokens, light/dark themes, larger controls, spacing and 48dp minimum touch targets. No prominent Hide/Show control; authentication, automatic locking and screenshot protection remain.
- Home shows recorded net balances, safe-to-spend with completeness checks, income, spending, budget, category breakdown and actual savings. Scour Email, Scan Bill and Add Bill are visible actions.
- Monthly overall/category budgets, editable warning thresholds, remaining amounts, category/merchant drilldown, date filters and monthly spending comparisons. Optional local notifications use persisted threshold deduplication and quiet hours. Checks run after recorded changes; no continuous background monitoring.
- Multiple actual savings accounts and named goals with account-linked allocations, priorities, deadlines, contribution pace and history. Allocations cannot exceed actual savings; savings and goal allocations are not deducted twice from safe-to-spend.
- Camera/gallery receipt scanning with bundled on-device Latin OCR, text sharing and editable review before posting an expense. Explicit payable totals only; conflicting or missing totals require review. Payslips, statements and unpaid invoices remain supporting evidence.
- Native Google authorization and multi-account Gmail discovery implementation, bounded date searches, stable message IDs, review queue, cancellation and revocation. **Cloud configuration and live Gmail verification are pending.** Current extraction covers message bodies and attachment metadata, not attachment contents. See [Gmail setup](docs/GMAIL_SETUP.md).
- Existing exact minor-unit ledger, transfers/refunds, encrypted atomic storage, portable encrypted backup, CSV import/export and learned merchant categories remain.

## Install and begin

Use the locally signed `Noesis-Finance-v0.4.0-debug.apk` from the delivered releases folder. Install over the existing app; preserve the signing identity and data. Do not uninstall a data-bearing installation to resolve a signature mismatch. CI APKs use a different disposable debug key.

1. Set a secure device PIN/password/pattern, install and authenticate.
2. In Settings → My account and balances, add real bank, cash, savings or credit accounts with opening balances immediately before recorded transactions. Do not duplicate a bank balance as a debit-card balance.
3. Review safeguards and reservations. Additional protected reserves must be outside savings accounts; posted expenses must not remain reserved as pending bills. Confirm coverage, which expires after seven days.
4. In Spending, set the monthly and optional category budgets. Enable notifications only if wanted. In Goals, allocate existing savings or record an actual transfer into savings.
5. Scan a synthetic receipt and review every proposed field. Scour Email opens Google authorization directly; provider configuration must still exist for connection to succeed. Authorization never automatically posts a cash transaction.
6. Create and restore a synthetic portable encrypted backup before relying on the application.

A secure phone has not yet been available for positive PIN/biometric and end-to-end phone testing. Native layouts were measured at 360/390/412dp on authorized Android test hardware, including enlarged text. This does not replace a real-phone test. Use synthetic records until that validation is complete.

## Build and verification

JDK 17, AGP 8.7.3, SDK/build-tools 35, Gradle 8.9 wrapper with distribution checksum. Existing tools live in `Documents/Codex/Local Assistant/Android`; Android Studio is unnecessary.

```powershell
.\Build.ps1
# Cached dependencies:
.\Build.ps1 -Offline
```

Pass `-JavaHome` / `-SdkRoot` for other existing installations. The script creates ignored local.properties and runs JVM tests, lint and debug APK/test APK assembly. CI executes those checks and uploads artifacts; it does not execute connected-device tests. See [test evidence](docs/TEST_RESULTS.md).

## Recovery and current limits

AES-256-GCM storage requires a recently authenticated device key. Portable backups have a separate password; losing both device key and backup password loses the records. Restore fully validates before explicit atomic replacement, not merge. Decryption/schema errors preserve the original file and block edits. Schema 1 encrypted records migrate to schema 2; original plaintext SharedPreferences migration remains pending and is blocked rather than overwritten.

The store is bounded to 16 MiB / 20,000 transactions. RSD/EUR remain separate. Manual coverage cannot prove that every bank record is present. No external AI provider, desktop synchronization, server pairing or payment execution is implemented; desktop/server work is excluded from this programme. Gmail attachment parsing, PDF/XLSX/OFX profiles, durable background discovery, broad reconciliation/undo, teaching administration, subscriptions and advanced scenarios remain future work. The 95% automation target is unmeasured.

## Project documents

- [Current status](PROJECT_STATUS.md) and [exact next steps](NEXT_STEPS.md)
- [Architecture](docs/ARCHITECTURE.md), [security](SECURITY.md), [roadmap](docs/ROADMAP.md)
- [Gmail setup](docs/GMAIL_SETUP.md), [integration boundaries](docs/INTEGRATIONS.md), [CSV profile](docs/STATEMENT_IMPORT.md)
- [Changelog](CHANGELOG.md), [developer instructions](AGENTS.md)

Development continues on `feature/noesis-android` in the existing public repository. Never commit financial records, tokens, passwords, private configuration or signing keys.
