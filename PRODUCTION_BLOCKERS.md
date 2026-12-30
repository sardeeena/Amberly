# Production Blockers

The codebase is verified locally with zero demo data in `app/src/main/` and strict authentication gating. The following **external** items must be completed outside this container before live production release.

## 1. Live Supabase Credentials (Required to Pass `BackendUnavailableScreen`)
- `.env.example` holds placeholder values (`MY_SUPABASE_URL`, `MY_SUPABASE_PUBLISHABLE_KEY`).
- **Action:** Set real `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` (`sb_publishable_...`) in **AI Studio Secrets** (and CI/release build secrets), then rebuild. Never place `sb_secret_...` or `service_role` keys in Android.

## 2. Supabase Database Migrations & Seeded Staff Account
- Migrations (`supabase/migrations/20261229000100` through `20261229000600_amberly_production_hardening.sql`) have **not** been deployed to live staging/production from this container.
- **Action:** Apply migrations in order on staging first, verify RLS policies and RPCs (`get_my_access_context`, `complete_task_atomic`, `submit_survey_atomic`, `redeem_reward_atomic`, `request_withdrawal_atomic`, support/profile/admin RPCs), and assign initial `super_admin` role in `user_roles`.

## 3. Supabase Auth Redirect URLs & SMTP Email Delivery
- Registration verification and Forgot/Reset password flows rely on:
  - Deep links registered in `AndroidManifest.xml`: `amberly://auth/verify` and `amberly://auth/reset-password`.
  - **Action:** Add both redirect URLs to Supabase Auth URL Configuration and configure a production SMTP provider with sender authentication (SPF/DKIM/DMARC). Test real signup confirmation, duplicate email handling, and password recovery emails end-to-end.

## 4. External Payout Provider Integration
- Real-money payouts remain intentionally locked off (`real_payments_enabled = false`) and `payout-webhook` fails closed (`503`) until HMAC secret and provider credentials are configured.
- **Action:** Select payout rail provider, configure webhook signing secret, deploy Edge Functions, and perform sandbox reconciliation before enabling `real_payments_enabled`.

## 5. Push Notifications (FCM)
- Realtime updates handle in-app sync while the app is open, but background push delivery requires Firebase Cloud Messaging server keys and token registration.

## 6. Device / Emulator QA & GitHub Actions CI
- This container has no `.git` directory, no Android Emulator, and no ADB.
- **Action:** Commit/push these changes to GitHub (`sardeeena/Amberly`), verify `.github/workflows/android-ci.yml` passes (including the new `check_no_demo_data.sh` step), and run manual QA on physical Android devices (deep links, dark mode, tablets, network loss/recovery, token expiry, screen rotation).

## 7. Optional Technical Cleanup (Non-Blocking)
- Migrate `SupabaseAuthRepository.kt` from deprecated `SessionStatus.RefreshFailure.cause` to `AuthEvent.RefreshFailure`.
- Consider a planned Room filename migration away from `amberly_local_prototype.db` in `AmberlyDatabase.kt` once ready to migrate existing installations.
