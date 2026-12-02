# Executed checks — 0.4.0

| Check | Actual result |
|---|---|
| Build.ps1 -Offline | Success, 26 seconds; app/test APKs assembled |
| JVM tests | 64 passed, zero failures/errors: 19 financial, 14 import/backup, 16 planning, 13 discovery, 2 dashboard |
| Android lint | No issues found |
| Connected instrumentation | 12 passed, 122.648 seconds; API 30 authorized Android TV |
| Layout coverage | Tests now cover four-tab navigation, no Accounts tab, equal capture button sizes, direct Gmail UI without setup checklist, six screens at 360/390/412dp, both themes and font scale 1.4 at 390dp |
| Dashboard model checks | Exact currency/period separation, additional payer income, transfer exclusion, refund-negative spending and savings/goal allocation versus cash flow |
| Signature | Valid v2 signature; same local debug certificate as previous APK |
| APK SHA-256 | 63a02370087ae6db73dbf0d2ba21e69324f238375e69cde91e86406f09b2c313 |
| Hosted CI | Success for f511741; run 46855077071; APK/reports uploaded |
| Daily report | Automation daily-financial-email-report created ACTIVE for 09:00; no real mailbox read during development |
| Positive secure-phone authentication | Not executed: no authorized secure phone available |
| Live Android Gmail authorization | Not executed: provider configuration still missing |

All financial fixtures and captured native views use synthetic data. The API 30 Android TV is authorized test hardware; test-key encryption and in-memory UI injection do not prove production biometric/PIN success. No installed ledger data was cleared. Daily chat reports and Android OAuth are separate authorizations and do not synchronize.

Prior 0.3.0 checkpoint: 62 JVM tests, clean lint, 12 device tests passed in 121.739 seconds and hosted run 46850212735 succeeded. That result remains historical, not a claim about unexecuted 0.4.0 checks.
