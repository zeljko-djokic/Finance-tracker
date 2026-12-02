# Architecture — 0.5.0

Native Java, API 26+, application ID `com.noesis.finance`. The existing native implementation is retained. Production dependencies now include Google Play services authorization, bundled ML Kit Latin text recognition, AndroidX Core and ExifInterface. No backend or desktop synchronization belongs to the current programme.

## Components

- `Money`: exact checked minor-unit arithmetic, decimal parsing and explicit dated-rate conversion helpers.
- `Ledger`: accounts, canonical transactions, transfers/refunds, coverage, categorization, duplicate warnings and encrypted audit history. Schema 2 adds budgets, goals, notification state and discovery evidence/account records.
- `Planning`: Android-independent monthly/category budget calculation, spending breakdown, projections, actual savings, goal allocations/history and validation.
- `BudgetPolicy`: Android-independent threshold crossing, persisted deduplication, rearming and quiet hours. `BudgetNotifications` bridges these signals to private Android notifications after a successful save.
- `StatementCsv`: strict seven-column UTF-8 import, stable source IDs, fingerprints and all-or-nothing reviewed candidates.
- `ReceiptParser`: conservative deterministic observations, explicit payable totals and document classification. `ReceiptOcr` bounds and orients images and runs the bundled Latin recognizer off the UI thread. Human review precedes posting.
- `GmailDiscovery`: fixed-host HTTPS Gmail read-only adapter, pagination/cancellation, date bounds, MIME body extraction and stable evidence IDs. Authorization uses Google's native AuthorizationClient. No AI interprets messages, and no discovered document automatically creates a cash entry.
- `LedgerRepository`: bounded AES-256-GCM snapshot in no-backup storage, authenticated Keystore key, AtomicFile/fsync and saved-byte verification. UI switches to a candidate only after successful persistence.
- `BackupCodec`: independent portable AES-GCM envelope with random salt/nonce and PBKDF2-HMAC-SHA256 (600,000 iterations). Explicit restore validates first and rotates the device key.
- `DesignTokens`: shared palette/spacing. `MainActivity`: Home/Spending/Goals/Noēsis navigation with secondary account management, forms, authentication and worker orchestration. The activity remains large; further extraction should preserve tested behavior rather than introduce a framework rewrite.

## Financial meaning

Opening balances are immediately before recorded history. Credit liabilities are negative. Same-currency transfers are one linked transaction, with no income/expense. Refunds and reimbursements reduce net spending. Debit cards must not duplicate their underlying bank funds. RSD/EUR are never silently combined.

Safe-to-spend protects actual positive savings balances, positive credit-card balances, additional reserve/committed funds outside savings, unpaid bills and unposted pending expenses. Goal allocations are reservations within savings, not another subtraction. Allocations across goals cannot exceed the linked account's actual funds. Expected income does not create current spending power. Manual coverage expires after seven days and cannot prove all bank records are present.

Monthly budgets are separate by currency/month/category and distinguish absent, disabled and explicit zero caps. Custom range spending does not imply a monthly budget comparison. Month-end run rate is a simple labeled linear estimate, not a guarantee.

## Data lifecycle and limits

Schema 1 encrypted data is upgraded in memory to schema 2, preserving account/transaction history and adding empty new collections. Existing savings invalidate old coverage so outside-savings reservations must be reviewed. Persistence occurs through the existing validated atomic save. Unknown schemas fail closed. Original plaintext SharedPreferences installations remain detected/blocked pending a tested migration.

Snapshots are bounded to 16 MiB, 20,000 transactions and 1,000 accounts. Transaction UI is paginated; export covers all records. Gmail stores reviewed evidence separately from canonical cash entries, with stable source links. Current evidence includes body observations and attachment metadata, not attachment payload parsing. Cancellation discards an uncommitted scan batch; there is no durable WorkManager/history-cursor discovery yet.

Tokens are transient worker values managed through Google authorization; they are not serialized in the ledger or backup. Local OCR does not upload images. Camera captures use private cache/FileProvider and are removed after processing/cancellation; crash-leftover cache cleanup remains a hardening item. No external AI, payment execution, server pairing or desktop synchronization exists.

Tests use synthetic records, isolated storage/key namespaces and in-memory UI fixtures. Layout measurements on an Android TV do not establish secure-phone authentication or phone compatibility.

## Visual dashboard and entry flow

DashboardData derives exact six-month income/net-spending series, payer-based income sources, category totals and actual savings/allocations from the existing ledger. FinanceChart renders native Canvas bars and rings; only pixel ratios use floating point. Text legends and accessibility descriptions retain exact minor-unit values. Refund-negative categories are listed outside positive ring shares. Monthly cash flow is explicitly distinct from actual savings. FingerprintView is a retry affordance; the existing system prompt performs authentication automatically on entry, with device-credential fallback and no custom biometric collection. Cancelling does not trigger a prompt loop.

The normal Gmail flow opens native consent directly, remembers independently authorized accounts and starts a reviewed scan. Provider registration is still required; removing setup instructions does not create or bypass authorization. The user chose daily chat reports separately; no OpenAI API credential, scheduled ChatGPT worker or chat-to-ledger synchronization is present in the Android app.

## 0.5 discovery bridge

ReviewFeed validates bounded untrusted proposal JSON, source IDs, exact integer money, currencies, dates and evidence. It builds reviewed candidates, links existing accounts without overwriting balances, preserves unresolved items and rejects immutable-source changes. DocumentDates selects printed receipt dates rather than search periods. MainActivity reads/writes a user-selected document through the Android Storage Access Framework; manual scanRequest is a separate lifecycle from canonical transaction approval. The companion AI automation owns monthly/on-request discovery and private-file updates. The hourly checker does not mean hourly Gmail access. No OpenAI secret or private feed ID is bundled. See AI_FEED.md for limits and concurrency/recovery boundaries.
