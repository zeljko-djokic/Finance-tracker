# Advanced direct Gmail setup

Version 0.5 normally uses the private AI Drive report through Android document access; these developer steps are only for the advanced direct Gmail adapter. See AI_FEED.md.

Status: native authorization and discovery code exists in 0.4.0; no live mailbox has been connected or scanned during development. You confirmed that no Google Cloud project exists yet. The following setup is required. Do not send Google passwords, client secrets or tokens to the developer.

## Google Cloud configuration

1. Open [Google Cloud Console](https://console.cloud.google.com/) with the Google account that should own the project. Create a project for Noēsis Finance.
2. Enable the [Gmail API](https://console.cloud.google.com/apis/library/gmail.googleapis.com) in that project.
3. In Google Auth Platform, configure Branding, Audience and Data Access. Supply your own support/contact details. For a personal Gmail account use an External audience in Testing and add each intended Gmail address as a test user. An Internal audience is available only where supported by your Workspace organization. Follow the console's current prompts and any provider verification requirements.
4. Add the scope `https://www.googleapis.com/auth/gmail.readonly`. This is broad read-only mailbox access and is classified as restricted; the app's financial search query does not narrow Google's permission grant. It cannot send, delete or modify mail with this scope. Public distribution may require additional verification; Testing is not a public-release shortcut. See [official scopes](https://developers.google.com/workspace/gmail/api/auth/scopes) and [OAuth setup](https://developers.google.com/workspace/guides/configure-oauth-consent).
5. Create an **Android OAuth client** for package `com.noesis.finance` with the signing certificate SHA-1 below. Native authorization uses package/certificate registration. This flow does not need a web client secret or a backend.

Local development certificate SHA-1:

```text
60:A8:F9:82:DC:C6:5B:A6:DE:73:80:B7:3B:6D:C4:D6:97:E8:47:43
```

This public certificate fingerprint is not a private signing key. It matches the locally signed delivered APK. CI debug artifacts have a different disposable certificate; do not register them as a replacement or uninstall your existing app to use one. A future release signing key needs its own OAuth registration.

## On the Android device

1. Install the locally signed APK on a secure test phone with Google Play services and internet access.
2. Tap Scour Email. The app opens Google authorization directly; there is no setup-complete checkbox or instruction screen.
3. Select the intended account and complete Google's consent UI. Connection then starts the selected-date scan. The app verifies the Gmail profile before storing a connected account record. Repeat separately for another account.
4. Choose a small date range and start discovery. Inspect the evidence queue and account status. Cancel must preserve existing ledger records; reconnect if consent/token access expires.
5. Review a synthetic receipt proposal and confirm account/date/currency/amount before posting. Repeat the range and verify that stable message IDs prevent duplicate observations. Revoke access through the app and Google account controls when finished.

The implementation follows [Android authorization guidance](https://developer.android.com/identity/authorization). Access tokens remain in worker memory; Google Play services manages authorization. No token, password or client secret is written to the financial ledger, backup or Git repository.

## What discovery currently does

Date-bounded English/Serbian Latin/Cyrillic financial queries, pagination and at most 500 new messages per pass; bounded message text; attachment names/types as metadata; stable account/message evidence IDs; separate per-account status; explicit review. A previous successful date can seed an overlapping next range. Known IDs allow subsequent passes to continue bounded searches.

It does **not** yet parse PDF/image/XLSX attachment contents, maintain Gmail history cursors, run durable scheduled background scans or provide complete bank-statement reconciliation. A payslip proves a payroll document exists, not that salary arrived. An invoice is not proof of payment. No external ChatGPT/Gemini inference is invoked by this version; arithmetic and posting decisions stay deterministic and reviewed.

## If connection fails

Verify the active Cloud project, enabled API, exact package/SHA-1, configured test-user address and requested scope. Confirm Google Play services availability and network access. A provider error must remain an error; never manually mark an account connected to hide it. If testing cannot proceed, keep manual capture/CSV workflows available and record the provider error without tokens or message contents.

## Daily chat reports

The user chose a separate daily report in this chat. A daily 09:00 Europe/Belgrade financial-email report was scheduled through the app automation tools. It uses only Gmail accounts actually authorized through that connector, not all accounts registered on an Android phone. It does not write to or synchronize with the Android ledger. Android Gmail consent and developer OAuth registration remain separate. No OpenAI key or background ChatGPT client was added to the APK.
