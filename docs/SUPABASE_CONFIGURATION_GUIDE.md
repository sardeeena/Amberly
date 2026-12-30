# Supabase Configuration Guide

## 1. Existing AI Studio Secrets (Already Configured for Debug)
Debug builds already receive `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` (`sb_publishable_...`) through `BuildConfig` from AI Studio Secrets. Do **not** commit `.env` files or embed `sb_secret_` / legacy `service_role` keys in Android source code.

- **`apikey` header:** Uses the modern publishable key (`sb_publishable_...`).
- **`Authorization` header:** Uses the signed-in user's JWT (`Bearer <access_token>`).
- **Release builds:** `app/build.gradle.kts` includes `validateReleaseSupabaseConfig` (attached to `assembleRelease` and `bundleRelease`), which blocks placeholder, non-HTTPS, or secret/service-role values with redacted diagnostics. Provide real `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` via `.env` / CI secrets before building release APKs/AABs.

## 2. Applying the New SQL Migrations (Manual / Approved Release Step)
Do **not** run production migrations automatically from untrusted environments. Review and apply in sequential order using the Supabase CLI or SQL Editor:
1. Verify migrations `20261229000100` through `20261229000600` are applied.
2. Apply `supabase/migrations/20261230000700_amberly_production_completion.sql`.
3. Apply `supabase/migrations/20261230000800_amberly_security_and_deletion_fixes.sql` (fixes account deletion immutable-trigger deadlock, adds `register_device_token` RPC, and hardens `request_withdrawal_atomic` ownership/locking).
4. Confirm tables exist: `payment_methods`, `device_tokens`, `notification_deliveries`, `support_attachments`, `account_deletion_requests`, `retained_financial_records`.
5. Confirm `platform_settings.real_payments_enabled` remains `false`.

## 3. Deploying Edge Functions
`supabase/config.toml` enables `verify_jwt = true` for both new functions:
- `send-push-notification` (`supabase/functions/send-push-notification/index.ts`)
- `delete-account` (`supabase/functions/delete-account/index.ts`)

Required **server-only** Supabase Function secrets (never placed in Android):
- For `delete-account`: standard Supabase `SUPABASE_URL` and service-role admin key provided in the Edge runtime environment.
- For `send-push-notification`: Firebase Cloud Messaging HTTP v1 service account credentials (project ID, client email, private key) stored strictly in Supabase Edge Function secrets.

Deploy when approved:
```bash
supabase functions deploy delete-account
supabase functions deploy send-push-notification
```

## 4. Auth & SMTP Configuration
- Supabase Auth email/password, password reset, and PKCE deep-link handlers are wired in `SupabaseAuthRepository` and `SupabaseDeepLinks`.
- Custom SMTP is **not** configured or verified in this workspace. Before production launch, configure a production SMTP provider in Supabase Auth settings (rate limits, sender domain SPF/DKIM/DMARC, confirmation & recovery email templates).

## 5. Storage Buckets
Confirm both buckets exist in Supabase Storage:
- `amberly-public-assets` (public read for catalog banners; staff-only write/delete)
- `amberly-private-attachments` (private; max 5 MiB; allowed MIME types: `image/jpeg`, `image/png`, `image/webp`, `application/pdf`; owner-prefixed paths `<userId>/<ticketId>/<file>`)
