# Production Blockers & Honest Status

This file lists every verified remaining blocker preventing immediate public store release. Nothing here is simulated or claimed complete without evidence.

## External / Deployment Blockers
1. **Supabase Migration & Edge Functions Not Deployed to Production**
   - `supabase/migrations/20261230000700_amberly_production_completion.sql` has **not** been applied to the production database.
   - `supabase/functions/delete-account/index.ts` and `supabase/functions/send-push-notification/index.ts` have **not** been deployed.
2. **Release BuildConfig Credentials Missing in Container**
   - `debug` `BuildConfig` has `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` (`sb_publishable_...`).
   - `release` `BuildConfig` still contains placeholders (`MY_SUPABASE_URL`, `MY_SUPABASE_PUBLISHABLE_KEY`) because `.env` / `.env.local` is absent here.
3. **Firebase Cloud Messaging Credentials Missing**
   - `app/google-services.json` is absent (`missingGoogleServicesStrategy = WARN`), so Android cannot generate real FCM tokens in this environment.
   - FCM HTTP v1 server service-account credentials are not configured in Supabase Function secrets.
4. **Release Signing Keystore / Env Vars Absent**
   - `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` are not set in this container; no signed release APK or AAB was produced. (`debug.keystore` and `debug.keystore.base64` remain intact.)
5. **Custom SMTP Not Verified**
   - Production email confirmation and password-reset delivery via custom SMTP is not configured or tested in this environment.
6. **Git Repository & Remote CI Unavailable Here**
   - `.git` is not present in this workspace. Changes cannot be committed or pushed, and live GitHub Actions runs for the updated `.github/workflows/android-ci.yml` (dynamic API `37.0`/`37` SDK install) cannot be inspected from here.
7. **No Emulator / ADB Runtime Verification**
   - Automated unit/Robolectric tests (89/89 passing), Android Lint (0 errors, 68 warnings), `:app:assembleDebug`, and `:app:compileReleaseKotlin` succeeded locally, but interactive runtime testing on a physical device or emulator (Auth deep links, SAF picker upload/download, FCM receipt, API 33+ notification prompt) is still required.

## Intentional Product Decisions (Not Bugs)
- **`real_payments_enabled = false`:** Withdrawals are tracked strictly as internal ledger requests; real third-party payout execution is intentionally disabled until payout rails, KYC/AML, and compliance reviews are completed.
- **Database filename `amberly_local_prototype.db`:** Intentionally retained in `AmberlyDatabase.kt` so existing device installations run `MIGRATION_1_2` cleanly without wiping persisted data.
- **Lint warnings:** `0 errors, 68 warnings` (primarily deprecated API notices and `UseKtx` style hints; non-blocking).

## Completed Local Verification Checklist
- `bash scripts/check_no_demo_data.sh`: PASS
- `:app:testDebugUnitTest`: 89 tests, 0 failures, 0 errors, 0 skipped
- `:app:lintDebug`: 0 errors, 68 warnings
- `:app:assembleDebug`: BUILD SUCCESSFUL (`app/build/outputs/apk/debug/app-debug.apk`, 30M)
- `:app:compileReleaseKotlin`: BUILD SUCCESSFUL
