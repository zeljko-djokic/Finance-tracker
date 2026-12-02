# Noēsis Finance — current status

## 0.4.0 debug evaluation, 2026-12-02

User revision: automatic biometric entry with a fingerprint scanner affordance; equal-size Scour Email/Scan Bill/Add Bill; direct Gmail connection rather than instructions; more colour and financial charts; remove Accounts as a primary tab. User explicitly chose a separate daily ChatGPT/chat financial-email report.

## Implemented

- System biometric/credential prompt opens on app entry without pressing Unlock; fingerprint icon retries after cancellation. Device credentials remain a fallback, encryption/authentication requirements remain enforced, and cancellation does not loop the prompt.
- Four tabs: Home, Spending, Goals, Noēsis. Account management is under Settings → My account and balances and the Home account summary. Existing accounts, balances, transactions, goals and signing identity are preserved.
- Three full-width capture buttons with identical 56dp heights/widths, comfortable spacing and teal/blue/purple colours; coloured headline/stat treatments.
- Native six-month income/net-spending bars, income-source and expense-category rings, and savings-allocation rings. Exact text legends/currency/accessibility descriptions accompany charts. Refund-negative categories are not rendered as positive ring shares. Cash flow is not described as savings.
- Scour Email opens native Google authorization directly, then scans; one remembered account starts directly, multiple remembered accounts can be selected. The setup checklist/checkbox is removed. Actual Google consent and developer OAuth registration remain necessary; no fake connected state or unauthorized enumeration.
- Daily financial-email report scheduled in this chat at 09:00 Europe/Belgrade, using only connector-authorized Gmail. It does not synchronize with the Android ledger and is not an OpenAI API worker embedded in the APK.

## Verification

Local Build.ps1 -Offline succeeds; 64 JVM tests pass (including exact chart currency/period/refund/transfer/savings checks). Android lint: No issues found. Final full device suite: 12 passed in 122.648 seconds, including native interface/layout, isolated storage/recovery, OCR and actual notification checks. Six screens were measured in both themes at 360/390/412dp, with font scale 1.4 at 390dp; equal capture sizes and four-tab navigation passed. Positive system biometric/PIN success is still untested because authorized hardware is API 30 Android TV without secure phone credentials.

## Continuity and limits

Existing repository: https://github.com/zeljko-djokic/Finance-tracker ; branch feature/noesis-android. Prior published documentation checkpoint 92f300e, prior 0.3 implementation 8bf80a5 with successful hosted run 46850212735. 0.4 implementation f5117414e6363628ad93abce816ee1b1e0f44af4 is published. Hosted validation succeeded: https://github.com/zeljko-djokic/Finance-tracker/actions/runs/46855077071 . Local JVM tests, lint, app/test APK assembly and the hosted job passed; CI does not execute the connected-device tests.

The user has not configured a Cloud project/Android OAuth client. Direct Gmail flow is implemented but live authorization remains unverified; removing the instructions cannot substitute for provider configuration. docs/GMAIL_SETUP.md retains developer setup details outside the normal user flow. Chat reports cover only accounts available to that connector, not every account on a phone. No personal finance data/mail was accessed during development.

Remaining scope is in NEXT_STEPS.md and docs/ROADMAP.md: attachment extraction, durable discovery, broader import/reconciliation, secure phone/lifecycle testing and later programme phases. Desktop/server synchronization remains excluded. This is a debug milestone, not a production/95%-automation claim.

Delivered locally signed APK: C:\Noesis\Finance\releases\Noesis-Finance-v0.4.0-debug.apk, also in task outputs/releases. SHA-256 63a02370087ae6db73dbf0d2ba21e69324f238375e69cde91e86406f09b2c313; 47,261,406 bytes; same local certificate; versionCode 4, minSdk 26, target 35. Synthetic previews and validation evidence are in task outputs/previews/v0.4.0 and outputs/validation/v0.4.0.
