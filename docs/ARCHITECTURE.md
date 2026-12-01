# Architecture

Native Java, API 26+, application ID `com.noesis.finance`. The initial Java UI is retained and reorganized, avoiding an unrelated language/framework migration before reliability is established. No third-party library is included in the production runtime. AndroidX/JUnit and a JVM JSON implementation are test-only dependencies.

- `Money`: exact minor units, Serbian/English decimal parsing, explicit-rate currency conversion with half-even rounding, configurable lesson price arithmetic.
- `Ledger`: accounts, original transaction values, transfers, refunds, monthly flows, reserved funds, deterministic categorization, duplicate candidates, schema validation and encrypted modification history. Independent of Android and AI.
- `StatementCsv`: strict reusable seven-column UTF-8 import profile, source IDs and content fingerprints, all-or-nothing candidate construction. Review precedes persistence. Equal amounts never imply an exact duplicate.
- `LedgerRepository`: single-writer, bounded, AES-256-GCM encrypted snapshot in Android no-backup storage. AtomicFile, explicit fsync and saved-byte verification. The UI switches to a candidate only after a successful save. Explicit restoration creates a new Keystore key, allowing recovery when an old device key is lost.
- `BackupCodec`: separate portable AES-GCM envelope with random salt/nonce and PBKDF2-HMAC-SHA256 (600,000 iterations, 256-bit key). Android and JVM round-trip tests use synthetic records.
- `MainActivity`: five primary sections, document-picker operations, privacy mode, system theme, device authentication and background backup KDF. It does not provide networking or AI inference.

The snapshot is capped at 16 MiB, 20,000 transactions and 1,000 accounts. The ledger list renders the newest 150 entries; export includes all entries. This is a deliberately small offline store, not a scalable multi-device database. Reviewed encrypted Room/SQLCipher migration is a later phase, rather than claiming ordinary SQLite is encrypted.

## Financial assumptions

Every account opening balance is immediately before its first recorded date. A debit card and its underlying bank account must not both represent the same funds. Credit liabilities use negative opening balances. Transfers are single linked transactions in the same currency, crediting the destination without creating income/expense. Cross-currency transfers are not automated.

Safe to spend = net recorded account balances − protected reserve − separate committed savings − unpaid obligations − unposted pending expenses. These four reservations must be disjoint. Posted costs must not be reserved again. Forecast income is excluded from current spending power. The app cannot infer missing bank transactions; manual confirmations expire after seven days. Forecasts are basic constant-flow scenarios, not guarantees.

## Data lifecycle and migrations

Schema 1 is the first encrypted ledger schema. Unsupported schemas are rejected, preserving the file. The original SharedPreferences prototype is detected and blocked rather than silently converted or overwritten. A tested legacy migration is still required for installations containing real prototype data. Portable restore replaces data only after full decrypt/schema validation and explicit confirmation; it is not a merge. All future migrations must be transactional and retain a tested recovery path.

UI previews in the test APK inject synthetic in-memory data to inspect layout and locking. This is test instrumentation, not a production authentication bypass. Positive biometric/PIN authentication needs a secure phone test.
