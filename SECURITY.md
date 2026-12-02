# Security and privacy — evaluation build

Local ledger encryption uses Android Keystore AES-256-GCM keys requiring recent device authentication. The GCM tag authenticates the local format header, key reference and ciphertext. A new nonce is generated for every write. Keystore hardware backing depends on the device; no hardware-backed guarantee is made. No key is exported from Android Keystore.

Android 11+ uses platform BiometricPrompt with strong biometrics or device credentials. Android 8–10 uses the secure device credential confirmation flow. A device without a secure PIN, password or pattern cannot use the production ledger. App sessions expire at the selected 1, 2 or 5 minute interval and on leaving the app, except pending document/camera pickers or Google consent; returned results must still pass the session-age check. Keystore authorization has a five-minute upper bound. All tracked financial dialogs close on lock; re-entry requires authentication; amounts are visible after unlock. FLAG_SECURE prevents ordinary screenshots/recents capture. Rooted/compromised OS protection, perfect JVM memory erasure and prevention of physical screen photography are not claimed.

The app requests biometric permission, internet/network state for optional Gmail access, and Android 13+ notification permission when requested by the user. Camera capture delegates to an installed camera app using a scoped private-cache FileProvider URI; no broad camera/storage/contacts/SMS permission is requested. Google authorization is explicit and separate for each account. Gmail read-only is broad mailbox read access; financial search filters do not narrow the OAuth grant. Access tokens remain transient and are not stored in the ledger, backup or source. No client secret is embedded. No external AI provider is invoked. Cloud backup and device transfer exclusions are configured, and the ledger lives in no-backup storage. No financial logging, analytics or crash-report SDK exists. Never add sensitive data to diagnostic logs.

Portable backups use password-derived authenticated encryption independent of the device key. Passwords require at least 12 characters, are never saved, and cannot be recovered. Use a long unique passphrase. Losing both device key and backup password loses the data. A validated restore rotates to a fresh key before atomic file replacement, after user confirmation. Older unused keys may remain until local data deletion; no previous plaintext snapshot is retained. Financial edit/delete history is intentionally retained within encrypted backups and storage.

CSV exports are explicitly confirmed plaintext transaction exports, not full backups. Leading spreadsheet formula markers are escaped. Backups, exports and any copies outside the app remain the user's responsibility. Delete all removes the app ledger/history/rules and its key namespace; it does not erase external files or promise forensic secure erasure of flash media.

This debug APK permits debugging and uses a development signing identity. It is not a production security release. Preserve the local debug signing key for updates; CI has a different disposable debug identity. Never uninstall a data-bearing installation to solve a signature mismatch. Export a verified portable backup first.

## Design references

- [Android Keystore parameters](https://developer.android.com/reference/android/security/keystore/KeyGenParameterSpec)
- [Android biometric and credential authentication](https://developer.android.com/identity/sign-in/biometric-auth)
- [AtomicFile contract](https://developer.android.com/reference/android/util/AtomicFile)
- [Room is an abstraction over SQLite](https://developer.android.com/training/data-storage/room)

No independent security audit has been performed. Positive biometric/device-credential unlock, real phone behavior, hardware key invalidation, storage exhaustion and broader Android-version coverage remain required before real-data release.

Bundled Latin OCR processes images locally. Financial notification details use private visibility with generic lock-screen public content; OS lock-screen policy still governs display. Imported documents and mail are untrusted data and cannot execute instructions. Temporary camera files are removed after processing/cancellation; crash-leftover cache cleanup remains pending. See docs/GMAIL_SETUP.md for actual provider setup and limitations. Desktop synchronization and server integration are excluded.

Version 0.4 opens the existing system authentication prompt automatically on entry. The fingerprint illustration only retries that system prompt; it does not read biometric data. Cancellation leaves the ledger locked without repeatedly reopening the prompt. Four-tab navigation preserves underlying account records. A separate daily chat automation may read connector-authorized Gmail at the user's request; it does not give the APK that authorization, bypass Android consent, store OpenAI credentials or write to the ledger.
