# Amberly Supabase Backend & Admin Console Guide

## 1. Architecture Overview
- **Source of Truth:** Supabase (PostgreSQL, Auth, Row Level Security, Storage, Realtime, Edge Functions).
- **Local Cache / Offline Mode:** Existing Room database + DataStore Preferences remain intact for fast rendering and offline fallback via `SyncingAmberlyRepository`.
- **Financial Integrity:** All monetary amounts use integer minor units (`BIGINT` cents in PostgreSQL, `Long` cents in Kotlin). Balances are guarded by row-level `FOR UPDATE` locking, unique `idempotency_key` constraints, and append-only `wallet_ledger_entries`.
- **Real Payments Locked OFF:** `platform_settings.real_payments_enabled`, `withdrawal_requests.is_simulated`, and the `admin-payout-simulator` Edge Function enforce simulated-only records.

## 2. Database Migrations (Version-Controlled)
Run in order against your Supabase project (not auto-deployed by this build):
1. `supabase/migrations/20261229000100_amberly_core_schema.sql` — Tables, minor-unit constraints, immutability triggers, storage buckets.
2. `supabase/migrations/20261229000200_amberly_rls_and_rbac.sql` — RLS enabled on every table, `SECURITY DEFINER` RBAC helpers, anti-privilege-escalation triggers, storage policies.
3. `supabase/migrations/20261229000300_amberly_rpc_functions.sql` — Atomic user and admin RPC functions (`complete_task_atomic`, `redeem_reward_atomic`, `request_withdrawal_atomic`, `admin_review_withdrawal`, `admin_adjust_wallet_ledger`, `admin_update_user_status`, `admin_assign_staff_role`, `admin_broadcast_campaign`, `admin_get_overview_metrics`).
4. `supabase/migrations/20261229000400_amberly_admin_review_rpcs.sql` — Survey submission, staff submission/response review, and analytics aggregation RPCs.
5. `supabase/seed.sql` — Roles, permissions, role mappings, and default `platform_settings`.

## 3. Bootstrapping Your First Super Admin
1. Create your account via Supabase Auth (or the in-app Sign-Up dialog).
2. In your Supabase SQL Editor, grant `super_admin` to your Auth user UUID:
   ```sql
   insert into public.user_roles (user_id, role_code)
   values ('<YOUR_AUTH_USER_UUID>', 'super_admin');
   ```
3. Sign out and sign back in inside Amberly — the **Admin Console** row will appear in **Profile** strictly for verified staff accounts.

## 4. Client Configuration (Secrets Panel)
Configure these two keys in the **Secrets panel in AI Studio** (never commit `.env`, and never embed `sb_secret_...` or legacy `service_role` keys in Android):
- `SUPABASE_URL` — e.g. `https://<project-ref>.supabase.co`
- `SUPABASE_PUBLISHABLE_KEY` — your project's modern publishable key (`sb_publishable_...`)

Legacy `SUPABASE_ANON_KEY` configuration has been removed. `SupabaseConfig.isValidPublishableKey()` explicitly requires the `sb_publishable_` prefix (min length 24) and rejects `MY_` placeholders, `sb_secret_...`, and `service_role` values.

> **Client Key Security Note:** Keys injected via `BuildConfig` are bundled into the APK and can be extracted by decompilation. Only `sb_publishable_...` belongs in the Android client; data access is strictly enforced by PostgreSQL Row Level Security (RLS) and server-side RBAC.

## 5. Auth Redirects, PKCE Deep Links & Android App Links
Amberly uses `FlowType.PKCE` with session persistence (`autoLoadFromStorage = true`) and automatic token refresh (`alwaysAutoRefresh = true`).

Configure the following redirect URLs in **Supabase Dashboard → Authentication → URL Configuration → Redirect URLs** (and mirrored in `supabase/config.toml`):
- `amberly://auth/reset-password`
- `amberly://auth/verify`

In `AndroidManifest.xml`, `MainActivity` uses `android:launchMode="singleTop"` and handles incoming deep links in both `onCreate()` and `onNewIntent()` via `supabaseClient.handleDeeplinks(intent)`.

For production **HTTPS Android App Links** (recommended over custom URL schemes so other apps cannot intercept links):
1. Host `https://<your-domain>/.well-known/assetlinks.json` referencing your release package name and SHA-256 signing certificate fingerprint.
2. Add an `android:autoVerify="true"` HTTPS `<intent-filter>` for your verified domain path (e.g., `https://<your-domain>/auth/reset-password` and `/auth/verify`) and add those HTTPS URLs to Supabase Redirect URLs.

## 6. Edge Function Environment Variables
In Supabase Edge Function secrets (server-side only, never Android), `supabase/functions/admin-payout-simulator/index.ts` expects:
- `SUPABASE_URL`
- `SUPABASE_PUBLISHABLE_KEY`

The function fails fast with HTTP `500` if required env vars are missing, and strictly keeps payouts simulated (`is_simulated = true`).

## 7. Admin Modules Included (13)
Overview, Users, Tasks & Offers, Surveys, Rewards Catalog, Wallet & Withdrawals (simulated only), Notifications & Campaigns, Support Tickets, Fraud & Reports, Analytics, Staff & Permissions, Platform Settings, and Audit Logs.

## 8. Dependencies
- `io.github.jan-tennert.supabase:bom:3.9.0` (`auth-kt`, `postgrest-kt`, `realtime-kt`, `storage-kt`).
- `io.ktor:ktor-client-core:3.6.3` & `io.ktor:ktor-client-okhttp:3.6.3`.
- `org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0` + `kotlin.plugin.serialization` aligned to Kotlin `2.4.21`.

## 9. Manual Staging Verification Checklist
Before production release, verify these live flows against a **staging** Supabase project (cannot be executed without staging credentials and email delivery):
- [ ] Apply migrations `20261229000100`–`20261229000400` and `seed.sql`.
- [ ] Confirm email sign-up delivers a verification email and `amberly://auth/verify` completes verification.
- [ ] Confirm duplicate email sign-up surfaces the duplicate account error cleanly.
- [ ] Confirm invalid password / unconfirmed email / offline errors display clear messages without simulating success.
- [ ] Confirm password reset email delivers a working link that opens `PasswordRecoveryDialog` via `amberly://auth/reset-password` and updates the password.
- [ ] Confirm session persistence across cold app restarts and automatic token refresh.
- [ ] Confirm `syncFromServer()` hydrates profile, wallet balance, ledger, task submissions, and notifications into Room.
- [ ] Confirm `submitSupportTicket()` creates linked `support_tickets` and `support_messages` rows visible in the Admin Console.
- [ ] Confirm RLS blocks regular users from reading/writing admin tables or self-granting roles.
- [ ] Confirm `admin-payout-simulator` returns `401`/`403` for non-staff callers and records simulated payouts only.

