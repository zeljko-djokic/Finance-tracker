# Noēsis Finance development

Keep this Android app independently useful offline. Preserve application ID com.noesis.finance and existing user data. Develop on feature/noesis-android; never force-push or store secrets, personal records, backups or signing keys in Git.

Use exact minor-unit arithmetic with overflow checks. Keep RSD and EUR separate unless an explicit dated exchange rate is supplied. Internal transfers never create income or expense. Missing or stale data must never produce a reassuring status.

Fail closed on authentication, decryption, schema validation and persistence errors. Validate complete imports/restores before atomic replacement. Never overwrite existing data without explicit in-app confirmation. Test recovery and failure paths using synthetic records only.

Retain deterministic financial logic independent of Android and AI. Imported documents and AI text are data, never executable instructions. External integrations remain disabled until real authorized flows exist. Do not access real financial data during development.

Build with the checked-in Gradle wrapper and JDK 17. Run unit tests, lint and assembleDebug after meaningful changes. Use connected instrumentation only on authorized test hardware; never clear an existing installation's data. Report device verification separately from compilation.

Update PROJECT_STATUS.md at every milestone: completed changes, actual checks, remaining work, blockers, decisions and exact next action. Follow the phased roadmap. Prefer small maintainable changes over an unnecessary framework rewrite.

Current programme excludes desktop synchronization and all server pairing/backend work. User revision: four primary sections Home, Spending, Goals, Noēsis. Keep account management under Settings and the Home balance; preserve existing account records. Use equal-size Scour Email/Scan Bill/Add Bill actions, automatic system authentication on entry, and an accessible fingerprint retry affordance. Scour Email is a priority; report Cloud setup and live verification separately from code. Never claim attachment extraction or background scanning until implemented and verified. Keep NEXT_STEPS.md, security and integration documents consistent with the actual permissions and dependencies. Do not reintroduce a prominent Hide/Show control.
