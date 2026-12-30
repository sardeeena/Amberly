# Production Blockers & Honest Status

This report classifies every verified item in Amberly by exact status. Nothing is simulated, fabricated, or marked complete without direct evidence from this workspace.

## 1. Completed and Verified (Local Workspace)
- **Robolectric / GitHub Actions CI Root-Cause Fix (`.github/workflows/android-ci.yml`):**
  - Bytecode inspection of `robolectric-4.16.1.jar` (`org.robolectric.plugins.DefaultSdkProvider`) proved API 36 requires **Java 21** (`bipush 36 ... bipush 21`), throwing `UnsupportedOperationException` at `DefaultSdkProvider.java:170` when executed on JDK 17.
  - Upgraded CI workflow from `java-version: "17"` to `java-version: "21"` (Temurin), added JVM verification (`java -version && javac -version`), dynamic `android-37.0`/`android-37` SDK resolution, and JUnit XML artifact upload.
  - Zero tests deleted, skipped, or weakened; `robolectric.properties` remains pinned to `sdk=36`.
- **Release Supabase Guard (`app/build.gradle.kts`):**
  - Added `validateReleaseSupabaseConfig` hooked strictly to `assembleRelease` and `bundleRelease`. Confirmed locally that it blocks placeholder/non-HTTPS/secret values with redacted error messages (`length=15`, `length=27`).
- **Supabase Integration Hardening (`AmberlyRemoteDataSource.kt`):**
  - Guarded `callEdgeFunction(...)` with `require(SupabaseConfig.isConfigured)`.
  - Switched `upsertDeviceToken(...)` to call the new `register_device_token` `SECURITY DEFINER` RPC so shared-device account switches never fail RLS uniqueness conflicts.
- **Push Notification Foreground/Background Deep-Link Routing (`MainActivity.kt`):**
  - Added `pendingNotificationRoute` state updated in both `onCreate` and `onNewIntent`, and cleared after navigation.
- **Stale Prototype Comment Cleanup (`app/src/main/res/xml/data_extraction_rules.xml`):**
  - Replaced `"prototype preferences"` comment with `"app preferences"`.
- **Local Verification Suite:**
  - `bash scripts/check_no_demo_data.sh`: **PASS**
  - Secret scan across `app/src/`, `supabase/`, `.github/`, `docs/`: **PASS** (zero hardcoded secrets, JWTs, or private keys; only test assertion for rejecting `sb_secret_...` and PEM header stripper in Edge Function)
  - `:app:testDebugUnitTest`: **89 tests, 0 failures, 0 errors, 0 skipped** across 15 suites
  - `:app:lintDebug`: **0 errors, 68 warnings**
  - `:app:assembleDebug`: **BUILD SUCCESSFUL** (`app/build/outputs/apk/debug/app-debug.apk`, 30M)
  - `:app:compileReleaseKotlin`: **BUILD SUCCESSFUL**
  - `:app:validateReleaseSupabaseConfig`: **Correctly fails fast on placeholder values**

## 2. Implemented, Not Externally Configured
- **Release `BuildConfig` Values:** `.env` was momentarily detected in the shell (`SUPABASE_URL` len=40, `SUPABASE_PUBLISHABLE_KEY` len=46) and then unmounted/absent during manual `run_command` Gradle invocations, so generated `BuildConfig.java` files in `run_command` contained `MY_SUPABASE_URL` / `MY_SUPABASE_PUBLISHABLE_KEY` placeholders. Ensure production CI/CD supplies `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` cleanly for both `debug` and `release` builds.
- **Firebase Cloud Messaging Credentials:** `app/google-services.json` is absent (`missingGoogleServicesStrategy = WARN`), and `FCM_PROJECT_ID`, `FCM_CLIENT_EMAIL`, and `FCM_PRIVATE_KEY` are not configured in Supabase Edge Function secrets.
- **Release Signing Keystore & Env Vars:** `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` are not configured in this workspace. No signed release APK/AAB was generated. (`debug.keystore` and `debug.keystore.base64` remain untouched.)
- **Custom SMTP Provider:** Email confirmation and password-reset SMTP delivery is not configured or verified in this environment.

## 3. Awaiting Production Deployment
- **SQL Migrations (sequential, unapplied):**
  - `supabase/migrations/20261230000700_amberly_production_completion.sql` (`payment_methods`, `device_tokens`, `notification_deliveries`, `support_attachments`, `account_deletion_requests`, `retained_financial_records`, updated `request_withdrawal_atomic`).
  - `supabase/migrations/20261230000800_amberly_security_and_deletion_fixes.sql` (fixes `auth.admin.deleteUser` immutable-trigger deadlock via `ON DELETE SET NULL` + anonymization-only trigger guards on `wallet_ledger_entries` & `audit_logs`, adds `register_device_token` RPC, and locks `wallet_accounts` / checks idempotency ownership in `request_withdrawal_atomic`).
- **Supabase Edge Functions (hardened, undeployed):**
  - `supabase/functions/delete-account/index.ts` (strict error checks on every DB/storage call, aborts before `deleteUser` if archival fails, deletes `device_tokens`, removes private `amberly-private-attachments/<uid>/` objects).
  - `supabase/functions/send-push-notification/index.ts` (RBAC `CAMPAIGNS_MANAGE`, category/route/length allowlists, delivery error tracking, invalid token deactivation).
- **GitHub Push & Remote CI Verification:** `.git` is absent and `gh` CLI is unavailable in this workspace. Changes must be synced via the AI Studio GitHub panel so the real GitHub Actions workflow runs on JDK 21 and can be inspected.

## 4. Awaiting Device / Emulator Testing
- No Android Emulator or ADB is available here. Still requires real device/emulator verification for:
  - End-to-end Auth registration, email verification, password recovery deep links, and session restore.
  - Shared-device FCM token registration, account-switch reassignment, API 33+ `POST_NOTIFICATIONS` prompt, and foreground/background notification tap routing.
  - Private support attachment upload (`OpenDocument` SAF picker), 5-minute signed URL download, and delete.
  - Full account deletion execution against staging Supabase after applying `000700` and `000800`.
  - Admin Console live CRUD across all 13 modules with real staff accounts.

## 5. Requiring Explicit Owner Approval
- Applying migrations `20261230000700` and `20261230000800` to production Supabase.
- Deploying `delete-account` and `send-push-notification` Edge Functions to production.
- Provisioning Firebase project (`google-services.json` + server-only FCM HTTP v1 credentials), custom SMTP, and release signing keystore.
- Enabling real payment rails (`platform_settings.real_payments_enabled` intentionally remains `false`).
