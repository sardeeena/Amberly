# Amberly Production Readiness Audit

**Date:** 2026-12-30  
**Scope:** Native Android (Kotlin, Jetpack Compose, Material 3), Supabase backend (PostgreSQL, Auth, PostgREST, Realtime, Storage, Edge Functions), Room, DataStore, and 13-module Admin Console.  
**Overall Release Status:** `IMPLEMENTED, NOT LIVE-VERIFIED` / `EXTERNAL CONFIGURATION REQUIRED` (external payouts remain intentionally hard-locked off).

## Status Legend
- `PRODUCTION VERIFIED` — Verified against the live production environment.
- `STAGING VERIFIED` — Verified against a live staging environment.
- `IMPLEMENTED, NOT LIVE-VERIFIED` — Code and SQL/Edge Function artifacts implemented and locally verified via Gradle/unit/Robolectric tests, pending execution against a live Supabase instance.
- `EXTERNAL CONFIGURATION REQUIRED` — Requires external credentials, project provisioning, or third-party service setup.
- `BLOCKED` — Blocked by missing credentials, provider selection, legal approval, or environment limitations.
- `NOT APPLICABLE` — Explicitly out of scope for this phase.

---

## Executive Summary

Amberly's demo-era shortcuts have been removed from cloud mode and replaced with real Supabase data flows, hardened PostgreSQL RPCs, strict role-based admin governance, sign-out cache hygiene, and comprehensive test coverage. All 71 automated JVM/Robolectric unit & Compose UI tests pass, `:app:lintDebug` reports **0 errors / 65 warnings**, and both `:app:assembleDebug` and `:app:compileReleaseKotlin` succeed.

Live staging/production verification **could not be executed in this container** because live Supabase credentials, SMTP, FCM (`google-services.json` push setup), payment provider credentials, a `.git` repository, and an Android device/emulator are absent here.

---

## Area-by-Area Audit Matrix

| Area | Summary of Findings & Remediation | Status |
|---|---|---|
| Demo / Mock Elimination (Cloud Mode) | Removed `MockRepository` imports from `SyncingAmberlyRepository` and `HelpSupportScreen`. Introduced `AppCatalogDefaults` for neutral guest state, default rules, milestones, payment method metadata, and production FAQ text. Signed-out cloud mode shows zero balances, empty ledger/notifications/tasks, and never displays `Layla Mansour`. `LocalAmberlyRepository` retains `MockRepository` strictly for explicit offline preview and legacy local unit tests. | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Published Catalog & Config Sync | `AmberlyRemoteDataSource` & `SyncingAmberlyRepository` now fetch real published `tasks`, `surveys`, `survey_questions`, `rewards_catalog`, `platform_settings`, and user-owned `support_tickets`. Empty server tables remain legitimately empty. Dynamic withdrawal limits and fees apply from `platform_settings`. | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Financial Integrity & Hardening | Sequential migration `supabase/migrations/20261229000600_amberly_production_hardening.sql` closes double-crediting in `complete_task_atomic`, enforces `account_status = 'ACTIVE'` across task/survey/reward/withdrawal RPCs, adds wallet initialization guards, decrements `spots_left`, revokes `PUBLIC`/`anon` execute on `SECURITY DEFINER` RPCs, and revokes `authenticated` execute on `write_audit_log`. `submitWithdrawal(simulateFailure = true)` is hard-blocked in cloud mode. | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Survey Submission Persistence | Wired `SurveyScreen` to `submit_survey_atomic` via `SyncingAmberlyRepository.submitSurveyResponse`, persisting answers (`singleAnswers`, `multiAnswers`, `ratingAnswers`, `textAnswers`), clearing local drafts on success, and handling `DUPLICATE_IGNORED`. | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| User Account Self-Service | Added `update_my_profile` and `request_account_deletion` RPCs and wired Edit Full Name & Account Deletion dialogs in `SettingsScreen`. Sign-out executes `clearUserCache()` across all 6 Room DAOs (`wallet`, `transactions`, `notifications`, `redemptions`, `task_progress`, `survey_drafts`) and unsubscribes Realtime. | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Support Tickets & Threads | Wired user ticket creation, ticket list sync, thread loading, and `reply_support_ticket_user` in `HelpSupportScreen`. Blocked fake preview submission when signed out in cloud mode. | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Realtime Lifecycle | Added user-scoped `observeUserRealtimeTables` (`wallet_accounts`, `notifications`, `withdrawal_requests`, `support_messages`) and guarded `supabase_realtime` publication enrollment in migration `000600`. | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| 13-Module Admin Console | Updated `AdminRepository` to call audited RPCs (`admin_reply_support_ticket`, `admin_update_ticket_status`, `admin_update_fraud_report`, `admin_update_platform_settings`). Added `ConfirmActionDialog` (with `destructive` error styling) for sensitive actions. Added `CONTENT_MANAGER` and `super_admin`-gated `SUPER_ADMIN` role toggles in `AdminStaffModule`. Added search/status filters across Tasks, Surveys, Rewards, Support, Fraud, and Staff plus quick user picker in Ledger Adjustments. | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| External Payouts & Webhooks | Added provider-independent columns on `withdrawal_requests`, `payout_webhook_events` ledger table (RLS-restricted to `WALLET_VIEW`), hardened `admin-payout-simulator`, and added fail-closed HMAC-SHA256 `payout-webhook` Edge Function (`503` until activated). Real payouts stay hard-locked off (`real_payments_enabled = false`). | `BLOCKED` (awaiting provider selection, legal review & approval) |
| Legacy Room Database Filename | `AmberlyDatabase.DATABASE_NAME` remains `"amberly_local_prototype.db"` intentionally to preserve existing local installations without destructive migration. | `NOT APPLICABLE` (retained for migration safety) |
| Push Notifications (FCM) | In-app notifications and Realtime refresh are implemented; external push delivery requires Firebase Cloud Messaging configuration and device token registration. | `EXTERNAL CONFIGURATION REQUIRED` |
| Live SMTP & Auth Redirects | Password reset / verification email delivery and deep-link redirects require Supabase Auth SMTP and redirect URL configuration. | `EXTERNAL CONFIGURATION REQUIRED` |
| Physical Device / Emulator QA | No ADB or Android Emulator exists in this build container; UI tests ran under Robolectric SDK 36. | `BLOCKED` |
| Git Push & GitHub CI | `.git` directory is absent in this workspace snapshot, so remote commit/push and GitHub Actions execution could not be performed here. | `BLOCKED` |
