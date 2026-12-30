# External Services and Credentials Checklist

All secrets and keys must be configured in **AI Studio Secrets**, **Supabase Edge Function Secrets**, or **CI/CD Secret Stores** — never committed to source control and never hardcoded in Android code.

| Service / Variable | Location | Purpose | Required Now? | Status |
|---|---|---|---|---|
| `SUPABASE_URL` | AI Studio Secrets / `.env` → `BuildConfig.SUPABASE_URL` | Supabase project REST/Auth/Realtime/Storage URL | Yes (cloud mode) | `EXTERNAL CONFIGURATION REQUIRED` |
| `SUPABASE_PUBLISHABLE_KEY` | AI Studio Secrets / `.env` → `BuildConfig.SUPABASE_PUBLISHABLE_KEY` | Modern client publishable key (`sb_publishable_...`). Safe for Android client with RLS enabled. | Yes (cloud mode) | `EXTERNAL CONFIGURATION REQUIRED` |
| `SUPABASE_SERVICE_ROLE_KEY` / `sb_secret_...` | Supabase Edge Functions **ONLY** | Server-side privileged operations inside Edge Functions. **NEVER** place in Android. | Yes (Edge Functions) | `EXTERNAL CONFIGURATION REQUIRED` |
| Custom SMTP Provider (e.g., Resend / Postmark / SES) | Supabase Dashboard → Auth → SMTP | Reliable email verification, password reset, and account alerts | Yes (production launch) | `EXTERNAL CONFIGURATION REQUIRED` |
| Auth Redirect URLs & Site URL | Supabase Dashboard → Auth → URL Configuration | Secure PKCE / password recovery deep-link targets | Yes (production launch) | `EXTERNAL CONFIGURATION REQUIRED` |
| Firebase Cloud Messaging (FCM) | `google-services.json` + server sender credentials + token registration | External push delivery for announcements, replies, and payout updates (in-app inbox already works) | Optional for soft launch, recommended for prod | `EXTERNAL CONFIGURATION REQUIRED` |
| Android Release Keystore & Play App Signing | Secure CI Secret Store / Google Play Console | Production APK/AAB signing | Yes (Play Store release) | `EXTERNAL CONFIGURATION REQUIRED` |
| `REAL_PAYMENTS_ENABLED` | Supabase Edge Function Secrets | Global kill switch for external payouts. Must remain `"false"` / unset until approved. | Keep OFF | `BLOCKED` |
| `PAYOUT_PROVIDER_CODE` | Supabase Edge Function Secrets | Identifier for selected external payout processor | Future payout phase | `BLOCKED` |
| `PAYOUT_WEBHOOK_SIGNING_SECRET` | Supabase Edge Function Secrets | HMAC-SHA256 secret verifying `payout-webhook` requests | Future payout phase | `BLOCKED` |
| `PAYOUT_PROVIDER_API_KEY` | Supabase Edge Function Secrets | Server-only API credential for payout disbursement adapter | Future payout phase | `BLOCKED` |
| Crash Reporting / Telemetry (e.g., Crashlytics / Sentry) | Android build + CI secrets | Production crash monitoring & ANR triage | Recommended for prod | `EXTERNAL CONFIGURATION REQUIRED` |
| Legal Policies (Privacy Policy, Terms, Account Deletion URL) | Hosted HTTPS web pages + Play Console Data Safety | Google Play compliance and user disclosures | Yes (Play Store release) | `EXTERNAL CONFIGURATION REQUIRED` |
