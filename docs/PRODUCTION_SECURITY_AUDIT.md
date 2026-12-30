# Amberly Production Security Audit

**Migration Reviewed:** `supabase/migrations/20261229000600_amberly_production_hardening.sql` (sequential; historical migrations `000100`–`000500` untouched).  
**Edge Functions Reviewed:** `supabase/functions/admin-payout-simulator/index.ts`, `supabase/functions/payout-webhook/index.ts`.

## Controls Implemented

| Control | Risk Addressed | Implementation | Status |
|---|---|---|---|
| Revoke `PUBLIC` / `anon` EXECUTE on `SECURITY DEFINER` RPCs | Unauthorized RPC invocation by unauthenticated callers | Explicit `REVOKE ALL ... FROM PUBLIC, anon` + `GRANT EXECUTE ... TO authenticated` across all core and admin RPCs. | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Protect `write_audit_log(...)` | Audit trail forgery | `REVOKE ALL ... FROM PUBLIC, anon, authenticated`. Only `SECURITY DEFINER` RPCs and triggers can append audit records. | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Notification Column Protection | Users altering notification title/description/category/ownership | `trg_notifications_protect_cols` restricts non-staff `UPDATE`s to `is_unread` only. | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Privilege Escalation Prevention | Non-`super_admin` staff granting or revoking `super_admin` | `admin_assign_staff_role` requires `public.has_role('super_admin')` and blocks self-revocation; UI `AdminStaffModule` mirrors this by hiding the `Super Admin` toggle for non-super-admins. | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Double-Credit Prevention | Re-claiming a task with a fresh idempotency key | `complete_task_atomic` locks `task_submissions` row and returns `DUPLICATE_IGNORED` if `reward_credited = true`, plus decrements `spots_left`. | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Account Status Enforcement | Suspended or restricted users claiming rewards or withdrawing | `account_status = 'ACTIVE'` enforced inside `complete_task_atomic`, `redeem_reward_atomic`, `submit_survey_atomic`, and `request_withdrawal_atomic`, and reflected in `WithdrawScreen`. | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Immutable Admin Mutation Auditing | Unaudited changes to catalog, fraud, support, and settings | Added `audit_table_mutation()` triggers on `tasks`, `surveys`, `rewards_catalog`, `fraud_reports`, `platform_settings`, and routed `AdminRepository` mutations through audited RPCs (`admin_reply_support_ticket`, `admin_update_ticket_status`, `admin_update_fraud_report`, `admin_update_platform_settings`). | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Secret Handling | Embedded service-role or secret keys in APK | Android uses only `BuildConfig.SUPABASE_URL` and `BuildConfig.SUPABASE_PUBLISHABLE_KEY` (`sb_publishable_...`). No `sb_secret_...` or service-role keys exist in `app/src`. | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Cross-Account Local Cache Leakage | Next user seeing previous user's Room data | Sign-out invokes `clearUserCache()` clearing all 6 DAOs (`wallet`, `transactions`, `notifications`, `redemptions`, `task_progress`, `survey_drafts`) and unsubscribing Realtime. | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Payout Boundary & Fail-Closed Webhook | Accidental real-money transfer or spoofed webhook | `real_payments_enabled` stays hard-locked `false` by UI, RPC, and DB `CHECK` constraint. `admin-payout-simulator` verifies JWT via `getUser()` and returns `503` if `REAL_PAYMENTS_ENABLED === "true"`. `payout-webhook` performs constant-time HMAC-SHA256 verification and fails closed with `503` until `REAL_PAYMENTS_ENABLED`, `PAYOUT_WEBHOOK_SIGNING_SECRET`, and `PAYOUT_PROVIDER_CODE` are provisioned. | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Sensitive Action Confirmations | Accidental destructive admin actions | Added `ConfirmActionDialog` (with `destructive` error styling) for user Restrict/Suspend, task/survey review, withdrawal approve/reject, ledger adjustment, campaign broadcast, ticket resolve/close, fraud resolve/dismiss, and staff role grant/revoke. | `IMPLEMENTED, NOT LIVE-VERIFIED` |

## Residual Risks & Required Live Checks
1. **RLS Negative Tests Against Live Staging:** Confirm with real JWTs that regular users cannot read other users' wallets/tickets/redemptions, cannot invoke admin RPCs, and cannot update restricted columns (`EXTERNAL CONFIGURATION REQUIRED`).
2. **Auth Brute-Force & Rate Limiting:** Configure Supabase Auth rate limits, CAPTCHA (if required), and MFA enforcement for `super_admin` and `finance_manager` accounts (`EXTERNAL CONFIGURATION REQUIRED`).
3. **Edge Function Deno Runtime Check:** Deploy and exercise `admin-payout-simulator` and `payout-webhook` against a live Supabase staging project (`IMPLEMENTED, NOT LIVE-VERIFIED`).
4. **Release Signing & Play Integrity:** Configure production upload keystore and App Signing outside the repository (`EXTERNAL CONFIGURATION REQUIRED`).
