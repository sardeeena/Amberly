# Security & Privacy

Amberly is a **local-only visual prototype**. Even without a live backend, baseline hardening is applied to prepare safely for future production development.

## Implemented Safeguards

- **Least-privilege Manifest:** Zero dangerous permissions requested; no internet permission required for offline prototype operation.
- **Backup & Data Extraction Rules:** Both `backup_rules.xml` and `data_extraction_rules.xml` exclude local Room databases, DataStore preferences, and shared preferences from automatic cloud backups.
- **Zero Hardcoded Secrets:** No API keys, OAuth tokens, or payment credentials exist in source code or Gradle files.
- **Input Validation:** Strict regex & `BigDecimal` parsing on withdrawal amounts; character ceiling on survey short-text input.
- **Database Integrity:** Room unique indices enforce idempotency on `transactions.idempotencyKey` and `redemptions.idempotencyKey`, and Room queries are strictly parameterized.
- **No WebView / Dynamic Code Loading:** Zero WebView surfaces or runtime code loading paths.

## Future Production Security Requirements (Before Live Backend)

When connecting a real backend and payout processor in a later phase, implement:

1. **Server-Authoritative Ledger:** Compute all balances, points conversions, fees, and eligibility checks exclusively on the server using append-only double-entry accounting.
2. **Idempotency Keys:** Require client-generated UUID idempotency keys verified server-side for every task claim, redemption, and payout request.
3. **Strong Authentication & Session Security:** Replace mock user state with verified OAuth/OIDC + short-lived tokens and step-up verification (passkey/biometrics) before withdrawals.
4. **Abuse & Fraud Controls:** Device integrity attestation, rate limiting, duplicate account detection, and manual review queues for high-value payouts.
5. **Transport & At-Rest Encryption:** Enforce TLS 1.3 with certificate best practices; encrypt sensitive cached PII if ever stored locally.
