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
Configure these two keys in the **Secrets panel in AI Studio** (never commit `.env`, and never put `SUPABASE_SERVICE_ROLE_KEY` in Android):
- `SUPABASE_URL` — e.g. `https://<project-ref>.supabase.co`
- `SUPABASE_ANON_KEY` — your project's public anon/publishable key

## 5. Admin Modules Included (13)
Overview, Users, Tasks & Offers, Surveys, Rewards Catalog, Wallet & Withdrawals (simulated only), Notifications & Campaigns, Support Tickets, Fraud & Reports, Analytics, Staff & Permissions, Platform Settings, and Audit Logs.

## 6. Dependencies Added
- `io.github.jan-tennert.supabase:bom:3.9.0` (`auth-kt`, `postgrest-kt`, `realtime-kt`, `storage-kt`) — latest stable 3.x series.
- `io.ktor:ktor-client-core:3.6.3` & `io.ktor:ktor-client-okhttp:3.6.3` — WebSocket-capable HTTP engine required by Realtime.
- `org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0` + `kotlin.plugin.serialization` aligned to Kotlin `2.4.21`.
