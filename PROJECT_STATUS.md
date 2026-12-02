# Noēsis Finance — 0.5.0 status

## Current behavior

Discovery-first setup replaces normal account-name/opening-balance entry with a private AI proposal report. The user approved Google Drive delivery and selected the primary Drive account. The private JSON file was created, owner-only permissions checked and complete byte readback verified. Authorized statements were inspected privately; no financial source documents, personal feed IDs or account values are in this repository or its automated fixtures.

Scour Email now connects a single Drive document through Android's system file picker. After connection, manual Scour queues a pending AI request in that document and verifies readback; Refresh results reads new proposals. The companion automation checks hourly but scans Gmail only for a pending request or the first day of an unprocessed Europe/Belgrade month. It updates the specific private file, preserves stable IDs and source evidence, and keeps approved Android records separate. Future scheduled execution is configured, not yet observed. The app refreshes after unlock, not through its authentication lock. Direct Gmail API scanning remains an advanced path with its original developer OAuth requirement.

Accounts have explicit evidence, currency and statement opening dates/balances. Missing values and unresolved evidence block approval; an existing account can be linked without replacing its opening/history. Supported settled payments can be reviewed individually or as a candidate batch; duplicates, similar payments and uncertain evidence remain held. No email/document instructions execute. Whole reports validate before encrypted caching, preserving earlier unresolved items and rejecting changed immutable source values.

Receipt dates now support ISO, Serbian four/two-digit year dates and labeled date preference; due/expiry dates are excluded. No receipt date is invented from today or the email arrival date. Scan-period controls are removed from the normal AI inbox. Chart/budget month selection remains where relevant.

Settings now has four grouped sections, Back navigation, cleaner headers and no irrelevant month selector. Bottom icons are 28sp with 72dp navigation targets. Existing records, app ID, signing identity, encryption, budgets, goals and charts remain.

## Verification checkpoint

Build.ps1 -Offline succeeds; 74 JVM tests pass (64 previous plus 10 feed/date/approval tests), lint reports No issues found. Local private-report parser validation succeeded without applying user records. A full 12-test device run passed before final refinements; the final rebuilt suite passed all 13 in 135.855 seconds, including real synthetic content-provider read/request-write, isolated encrypted cache and approval-screen checks. Layouts cover 11 screens, three widths and both themes, with enlarged text. Authorized device remains API 30 Android TV; successful secure-phone biometric unlock and live Drive provider consent/cache behavior remain unverified.

Implementation 11b308b8d17c2e11a5df26f4e0edec02f1443509 is published on feature/noesis-android. Hosted CI succeeded: https://github.com/zeljko-djokic/Finance-tracker/actions/runs/46933673750 . APK and validation artifacts were uploaded. Prior source bb003c6 / implementation f511741 retains successful 0.4 hosted run 46855077071. Never substitute prior checks for unexecuted current-version checks.

## Remaining limits and exact continuation

Use NEXT_STEPS.md. Complete real-phone file grant/read/write, lifecycle, offline/stale provider/cache and first scheduled AI request round-trip verification. Provider writes are not atomic with local ledger commits; the report has private snapshots/revisions and readback, while approved local data remains untouched on refresh failure. Broader transfer/loan/receipt-bank reconciliation, malformed-report/schema hardening, performance at limits, teaching administration and later roadmap features remain. No production-ready or 95% automation claim. No desktop pairing/server was added; the user expressly authorized this private cloud report channel.

Delivered APK: Noesis-Finance-v0.5.0-debug.apk, also in C:\Noesis\Finance\releases; same certificate, valid v2 signature. SHA-256 f22ecbaaf3a80c4afd2d3d3f7f9514f256201f9b4b4acbeb61d135223f4133b2, 47,290,744 bytes. Source and synthetic evidence accompany the task outputs.

The final coverage-explanation refinement was followed by successful rechecks of the two affected native UI/provider tests (27.596 seconds). The full 13-test suite had passed before that copy-only refinement; storage/crypto/model behavior was unchanged.
