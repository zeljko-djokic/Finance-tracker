# Integrations and boundaries

No external integration is functional in version 0.2.0. It has no network permission, tokens, API keys or payment-execution capability. Imported content is treated as financial data; no document instruction is executed. AI never participates in arithmetic or ledger existence.

## Gmail

An Android OAuth client registered to the final application/signing certificate and separately authorized accounts is required. Receipts generally require message-body access; Gmail's read-only scope is classified as restricted. Search filters narrow processing, not the OAuth scope itself. Do not imply receipt-only permission exists when the platform scope is broader. Account authorization, consent-screen configuration, any required verification and token lifecycle handling are pending. No Google password collection is permitted. [Official scopes](https://developers.google.com/workspace/gmail/api/auth/scopes).

## Google Wallet

The reviewed official Wallet Objects REST API manages issuer passes. It does not document a general consumer bank-card transaction history endpoint for this app. This is a conclusion from the reviewed API surface, not a claim that no Google product can access transaction history. No scraping, credential replay or unsupported consumer API has been implemented. Use bank CSV records through the supported profile; a compatible Wallet-export adapter requires a real documented format and further review. [Official Wallet API reference](https://developers.google.com/wallet/reference/rest).

## Noēsis server contract proposal

Keep the ledger private to the device. A future versioned summary endpoint should expose only currency, generation time, manual-confirmation time, data-completeness state, safe-to-spend when complete, monthly flows, protected funds, obligation totals and unresolved action counts. Merchant-level records and source documents should not be sent by default. Each summary must distinguish user-confirmed values from bank-verified data. Reject stale/out-of-order snapshots and unrecognized schema versions.

Use explicit pairing, revocable per-device credentials and authenticated HTTPS over a private network; no public port forwarding. Synchronization must retain stable IDs, modification versions, conflict records, tombstones and idempotency keys. Define and test conflicts/offline edits before exposing a sync control. The server must never execute payments or turn imported text into commands. This document is a proposed contract, not an implemented endpoint.

## Remaining integrations

Calendar read-only scheduling, financial Sheets, on-device receipt OCR, PDF/XLSX/OFX import adapters, background WorkManager checks and optional AI summaries are not implemented. Calendar events must never imply payment. Optional AI should receive a minimal authorized summary through a provider-independent interface with explicit cost limits. Offline deterministic functionality must remain available.
