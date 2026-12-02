# Private AI review feed

Version 0.5 uses a user-selected Google Drive JSON document as a serverless delivery channel. An independently authorized AI task reads relevant Gmail messages/attachments and writes proposals. Android reads the selected document through the Storage Access Framework after device unlock; it never receives Gmail passwords or an OpenAI API key. The normal path does not depend on this APK having its own Google OAuth client. Direct Gmail API access remains an advanced, separately configured feature.

The system document picker grants access to one selected report. The app takes persistable read/write URI permissions when supported. Read access refreshes proposals; write access lets the user queue a manual scanRequest. This is not access to all Drive files. Moving/deleting the file or revoking access requires reconnection. [Android document access and persisted grants](https://developer.android.com/training/data-storage/shared/documents-files).

## Schedule and request lifecycle

The companion AI automation checks for work hourly. It scans mail only on the first of an unprocessed Europe/Belgrade month or for a pending manual request. A manual button therefore queues work; it is not a synchronous AI API call. Reports are picked up when the app is unlocked. Automation runtime/connector availability and cloud-provider caching affect delivery. A future scheduled run and live phone/Drive consent have not been end-to-end verified by the development device.

scanRequest is `{id, requestedAt, status:"pending"}`. The worker preserves proposals, records completion and updates generatedAt. lastAutomaticMonth prevents repeating the automatic scan throughout the first day. A single report writer and a phone requester share the file; provider writes are not a transaction with the local ledger and do not offer a general compare-and-swap guarantee. Readback is checked; local approved records and the last successfully cached report remain available if refresh fails. Worker snapshots and Drive revision history support report recovery.

## Schema

Top-level schema is `noesis-review-feed/v1`, generatedAt is an ISO UTC instant, accounts and transactions are arrays. Optional notes explain coverage; lastAutomaticMonth and scanRequest coordinate discovery. Maximum input is 1 MB, 100 account proposals and 2,000 transaction proposals.

Each account has a stable id, name (mask account numbers), currency RSD/EUR, kind Bank/Savings/Cash/Credit card, openingMinor (exact signed minor units or null), openingDate (YYYY-MM-DD or null), sources and uncertainties. Each source has an id and summary. Unknown opening balances are not zero and cannot be approved as known balances. Opening dates represent the statement baseline, not the email arrival date. Approval adds an account only after explicit confirmation. Linking an existing account retains its existing opening balance and history. Historical baselines remain stale until coverage is actually reviewed.

Each payment has a stable id, accountId referencing a report account, type Income/Expense/Refund/Reimbursement, currency, amountMinor (exact positive minor units or null), date, merchant, category, settled boolean, sources and uncertainties. Dates come from document evidence. Bank posting dates and receipt purchase dates must be reconciled deliberately. Payslips alone do not prove salary deposits, invoices do not prove settlement, transfers do not create income/expense and loan principal is not spending. Unsupported transfers and ambiguous evidence stay out of clear-payment approval.

The app parses and validates the whole report before caching. It does not execute narrative instructions. Source identity/amount/date changes under an existing ID are rejected; corrections require explicit reconciliation/revision IDs. Earlier unresolved items survive later reports. Only source-supported, settled, dated payments for an approved/linked account can be approved. Exact duplicates are idempotent; similar payments are held. Group approval builds a candidate without changing the original ledger, then atomically saves after confirmation.

## Privacy and actual verification

The user's specific private file and account identifiers live in the automation configuration and private task artifacts, not this public repository. Owner-only permissions and uploaded-byte readback were checked. Actual authorized source processing is separate from synthetic regression tests and screenshots. The source archive contains no real financial records, statements, feed snapshots or tokens. A local content-provider integration test exercises read/request-write/approval-screen behavior in isolated storage; it does not prove live Google Drive consent on a phone.
