# Integration boundaries — 0.3.0

## Gmail

Native Google authorization and date-bounded Gmail read-only discovery are implemented but not live verified. Cloud project/OAuth setup is still required; see [Gmail setup](GMAIL_SETUP.md). Multiple accounts authorize separately. Body extraction and attachment metadata feed a review queue; attachments themselves are not parsed. No document automatically creates income/expense. Stable message IDs prevent repeat observations. Revocation and cancellation exist; durable background discovery/history cursors remain pending.

Financial search terms narrow processing, not OAuth permissions. Gmail read-only is a restricted scope and gives broad mailbox read access. Never collect Google passwords or embed client secrets. See [official scope classification](https://developers.google.com/workspace/gmail/api/auth/scopes).

## Capture

Bundled ML Kit Latin OCR runs locally on bounded camera/gallery images. Review and explicit account/currency/date/amount confirmation precede an expense. Cyrillic text classification exists for supplied text; Cyrillic optical recognition is not claimed. PDF/XLSX/OFX, QR and attachment extraction remain future adapters. See [ML Kit Android setup](https://developers.google.com/ml-kit/vision/text-recognition/v2/android) and [supported languages](https://developers.google.com/ml-kit/vision/text-recognition/v2/languages).

## Excluded or future integrations

Desktop synchronization and Noēsis server pairing are excluded from this programme. No server endpoint or pairing flow is implemented. Optional external AI, Calendar, Sheets and Wallet import are not implemented. The reviewed [Wallet Objects API](https://developers.google.com/wallet/reference/rest) is an issuer-pass API; no general consumer bank transaction feed is claimed. No unsupported scraping or credential replay is used.

Imported messages/documents remain untrusted data. They cannot issue commands, change security, execute payments or override deterministic arithmetic. Optional future AI requires explicit provider/cost/data controls and must leave offline ledger functionality available.
