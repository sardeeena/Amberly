# Final Repository Audit — Amberly Android

**Audit Basis:** Direct inspection of the current workspace files and Gradle/test/lint execution results.

## 1. Environment & Git State
- **Git repository (`.git`):** Not present in this cloud workspace. Commits, pushes, branch inspection, and remote GitHub Actions run URLs cannot be executed or inspected here.
- **SDK & Toolchain (locked):** AGP `9.1.1`, Gradle `9.3.1`, Kotlin `2.4.21`, `compileSdk = 37`, `targetSdk = 37`, `minSdk = 24`, Room `2.7.0`, DataStore `1.1.7`, `supabase-kt 3.9.0`, Ktor `3.6.3`, Robolectric `4.16.1`, `firebaseBom = "35.1.0"`.
- **Supabase BuildConfig:**
  - `debug`: `SUPABASE_URL` (length 40) and `SUPABASE_PUBLISHABLE_KEY` (`sb_publishable_...`, length 46) are populated via build configuration.
  - `release`: placeholders (`MY_SUPABASE_URL`, `MY_SUPABASE_PUBLISHABLE_KEY`) because `.env` / `.env.local` is not present on disk.
- **Firebase & Signing Files:**
  - `app/google-services.json`: absent (`missingGoogleServicesStrategy = WARN`).
  - `debug.keystore` and `debug.keystore.base64`: intact and unmodified.
  - Release signing env vars (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`), FCM server credentials, and SMTP env vars: not set in this container.

## 2. Completed Production Changes
1. **Financial Reconciliation & Durable Idempotency**
   - Added `PendingOperationEntity` (`pending_operations` table) and `PendingOperationDao`.
   - Upgraded `AmberlyDatabase` to `version = 2` with explicit `MIGRATION_1_2` and removed destructive fallback. (Note: `DATABASE_NAME = "amberly_local_prototype.db"` is preserved so existing device installations migrate in place rather than losing cached data.)
   - Removed fabricated balance math in `SyncingAmberlyRepository.completeTask()` and required `syncFromServer()` success before returning authoritative `LedgerOperationResult.Success` across all 4 financial mutations (`completeTask`, `submitSurveyResponse`, `redeemReward`, `submitWithdrawal`).
   - Added client-side fail-closed guard for disabled payment methods (`if (!method.enabled)`).
   - Added `WithdrawalState.PendingReconciliation` UI with **Refresh & Reconcile** action (`withdraw_reconcile_button`) and persisted active withdrawal key restoration across restarts.
2. **Prototype / Simulated UI Removal**
   - Renamed `PrototypeBanner` to `InfoNoticeBanner` and `AdminSimulatedNotice` to `AdminLedgerNotice`.
   - Removed `simulateFailure` parameter, `simulate_failure_button`, and preview/demo copy from `AmberlyRepository`, `SyncingAmberlyRepository`, `RewardsViewModel`, `WithdrawScreen`, `TaskDetailScreen`, `HelpSupportScreen`, and `AdminOperationsModules`.
   - Expanded `scripts/check_no_demo_data.sh` to guard against removed demo/preview copy and symbols.
3. **Database-Managed Payment Methods, FCM, Storage, Account Deletion**
   - Added `supabase/migrations/20261230000700_amberly_production_completion.sql` (not deployed to production).
   - Added `PushNotificationManager`, `AmberlyMessagingService`, `POST_NOTIFICATIONS` API 33+ Compose runtime flow, and `supabase/functions/send-push-notification/index.ts`.
   - Added `SupabaseStorageRepository` / `AttachmentValidator` and zero-permission `ActivityResultContracts.OpenDocument` picker in `HelpSupportScreen`.
   - Added `supabase/functions/delete-account/index.ts` and updated `SettingsScreen` confirmation phrase (`"DELETE MY ACCOUNT"`) and honest status display.
   - Added Payment Method Catalog editor inside `AdminPlatformSettingsModule` (`AdminGovernanceModules.kt`).
4. **CI Hardening**
   - Updated `.github/workflows/android-ci.yml` to resolve `platforms;android-37.0` or `platforms;android-37` and matching `build-tools;37.*` (fallback `36.0.0`) dynamically via `sdkmanager --list`.

## 3. Verification Results (This Workspace)
- `bash scripts/check_no_demo_data.sh`: **PASS** (zero forbidden demo or secret markers in `app/src/main`).
- `./gradlew :app:testDebugUnitTest --console=plain`: **89 tests, 0 failures, 0 errors, 0 skipped** across 15 test suites (including `ProductionCompletionTest`: 8 tests, `FinancialIntegrityAndSyncTest`: 11 tests, `ProductionReadinessTest`: 9 tests). Re-ran `ProductionCompletionTest` after final `PushNotificationManager` lint patch: **PASS**.
- `./gradlew :app:lintDebug --console=plain`: **0 errors, 68 warnings**.
- `./gradlew :app:assembleDebug --console=plain`: **BUILD SUCCESSFUL** (`app/build/outputs/apk/debug/app-debug.apk`, 30M).
- `./gradlew :app:compileReleaseKotlin --console=plain`: **BUILD SUCCESSFUL**.
- Signed release APK/AAB: **Not built** (no release signing env vars / keystore configured).

## 4. Notable Runtime / External Gaps
- No emulator or ADB available in this container; end-to-end runtime verification on a physical device/emulator is still required.
- SQL migration `20261230000700` and Edge Functions `delete-account` and `send-push-notification` have **not** been deployed to production Supabase.
- `real_payments_enabled` remains `false` (no real payout rail integration).
