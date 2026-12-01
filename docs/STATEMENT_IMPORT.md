# CSV statement profile

Ledger → Import statement CSV → choose account → select UTF-8 file → review → confirm. No bank account is connected. Prepare a compatible export locally; no real financial records were accessed during development.

Exactly these columns, in this order:

```csv
source_id,date,type,amount,merchant,description,category
synthetic-001,2026-12-01,Expense,"1.234,56",Example shop,Synthetic example,Groceries and essentials
synthetic-002,2026-12-01,Income,18.00,Example payer,Synthetic lesson,Other
```

Examples are synthetic; do not import them into a real ledger. The date must fall between the account opening date and today. Dates accept ISO YYYY-MM-DD or Serbian d.M.yyyy with an optional final period. Types: Income, Expense, Refund, Reimbursement. Amounts are positive; currency is determined by the selected account. Use quoted decimal-comma amounts in comma-delimited CSV. European `1.234,56` and English `1,234.56` are accepted. Semicolon-delimited exports require conversion; arbitrary bank-specific formats are not guessed.

`source_id` must be a stable bank reference or stable local row identifier. Repeated identical source ID/content is skipped. Reused source IDs with changed content stop the import for review. Distinct source IDs survive even when their amounts/merchants/dates match. Similarity creates a consolidated warning, not a silent merge. Blank categories use remembered merchant mappings, then small deterministic rules, then Other. All rows are validated before a single atomic commit; malformed files import nothing. Limits: 2 million text characters, 5,000 new rows and the overall ledger limits.

Preserve source IDs across repeated imports. New IDs for the same purchase will produce a duplicate candidate requiring review. A receipt and bank transaction are not automatically reconciled in this version. Full source evidence attachment, per-item merge/separate/undo and bank-specific saved mappings remain future work.

The CSV transaction export has a different, richer header and is intended for inspection. Use encrypted backup, not CSV export, for full restoration.
