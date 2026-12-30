# External API Integrations

| Integration | Status in Code | Environment / Secret Status | Notes |
| --- | --- | --- | --- |
| **Supabase Auth, PostgREST, RPC, Realtime, Storage** | Fully implemented (`supabase-kt 3.9.0`, Ktor OkHttp) | Debug `BuildConfig` has `SUPABASE_URL` & `SUPABASE_PUBLISHABLE_KEY`; Release has placeholders | Migration `20261230000700` not yet deployed to production |
| **Supabase Edge Function: `delete-account`** | Implemented (`supabase/functions/delete-account/index.ts`) and called via Ktor OkHttp | Not deployed in this workspace | Requires `verify_jwt = true` and confirmation phrase `"DELETE MY ACCOUNT"` |
| **Supabase Edge Function: `send-push-notification`** | Implemented (`supabase/functions/send-push-notification/index.ts`) using FCM HTTP v1 | Not deployed; FCM server credentials not set | Server-only creds required; logs delivery status and deactivates invalid tokens |
| **Firebase Cloud Messaging (Android client)** | `firebase-messaging` via `firebaseBom = "35.1.0"`, `AmberlyMessagingService`, `PushNotificationManager` | `app/google-services.json` absent (`missingGoogleServicesStrategy = WARN`) | Fails gracefully and reports honest config status in Settings |
| **Custom SMTP (Auth Emails)** | Supported by Supabase Auth | Not configured or verified here | Configure in Supabase Dashboard before public launch |
| **Real Payment / Payout Rails** | **Intentionally disabled** (`real_payments_enabled = false`) | No payout provider credentials configured | Withdrawals record internal ledger requests only; no real money transfers |
| **Existing Edge Functions (`admin-payout-simulator`, `payout-webhook`)** | Present under `supabase/functions/` | Not deployed/verified in this session | Keep internal simulation/webhook endpoints disabled or strictly signed in production |
| **GitHub Actions CI** | `.github/workflows/android-ci.yml` updated for API 37.0/37 dynamic install | `.git` absent here; cannot push or inspect live CI runs | Must verify green run on GitHub after pushing |
