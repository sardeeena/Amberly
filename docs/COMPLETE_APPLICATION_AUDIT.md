# Amberly — Complete Application Audit

**Repository:** `https://github.com/sardeeena/Amberly`  
**Audit Baseline Commit:** `447321170ee7a9841a166268f4d32ee43f55c0fa`  
**Scope:** End-to-end audit of every user-facing screen, all 13 Admin Console modules, Supabase Auth/Postgrest/Realtime/Storage/RPC/Edge Function integration, Room + DataStore persistence, offline/fail-closed behavior, security boundaries, responsive UX, and CI workflow.

## Classification Legend
- **VERIFIED** — Implemented and verified locally by automated unit, Robolectric, Compose UI, build, or static audit checks.
- **IMPLEMENTED, NOT LIVE-VERIFIED** — Code and schema/RPC paths are complete, but live execution against a provisioned Supabase staging instance, SMTP provider, or physical emulator/device has not occurred.
- **PARTIALLY IMPLEMENTED** — Works for a subset of scenarios; explicit gaps remain.
- **BROKEN** — Fails to meet required behavior (0 remaining known critical/high defects after this pass).
- **BLOCKED** — Cannot be verified in this environment due to missing external infrastructure (live staging Supabase credentials, SMTP server, Android Emulator/ADB).
- **NOT APPLICABLE** — Excluded by project constraints (e.g., real payment processing).

---

## 1. Executive Summary

Amberly's Kotlin/Jetpack Compose client, Warm Modern Rewards design system, Room/DataStore offline cache, Supabase Kotlin SDK (`3.9.0`) modern publishable-key integration (`SUPABASE_PUBLISHABLE_KEY` / `sb_publishable_...`), PKCE deep-link auth flow, PostgreSQL atomic RPCs, and 13-module Admin Console are structurally sound. During this audit, **16 concrete defects and polish gaps** were found and fixed across repository fail-closed enforcement, support/survey truthfulness, auth profile binding, deep-link error recovery, realtime channel lifecycle cleanup, admin validation/empty states/responsive wrapping, and GitHub Actions CI.

- **Build (`compile_applet` & `:app:compileReleaseKotlin`):** **VERIFIED** (0 errors)
- **Automated Tests (`:app:testDebugUnitTest`):** **VERIFIED** (51 tests, 0 failures, 0 errors, 0 skipped across 11 suites)
- **Android Lint (`:app:lintDebug`):** **VERIFIED** (0 errors, 65 warnings — locked dependency update hints, unused resources, launcher icon hints, 4 `ModifierParameter`, 2 `IntentFilterUniqueDataAttributes`)
- **Live Staging Supabase & SMTP:** **BLOCKED** (no staging credentials/SMTP configured in container)
- **Visual Device/Emulator QA:** **BLOCKED** (no Android Emulator or ADB available in container)

---

## 2. Defects Found & Fixed

| # | Area | Defect Found | Fix Implemented | Status |
|---|---|---|---|---|
| 1 | `SyncingAmberlyRepository` | `completeTask`, `redeemReward`, and `submitWithdrawal` fell back silently to local Room mutations when Supabase was configured (`client != null`) without an active session. | Fail-closed: returns `LedgerOperationResult.ValidationFailed("Sign in to your Amberly account...")` when `client != null && !hasActiveSession()` and leaves local ledger untouched. Calls `syncFromServer()` after successful or duplicate-ignored RPCs. | **VERIFIED** |
| 2 | `SyncingAmberlyRepository` | `submitSupportTicket` risked sending empty `id` / `created_at` strings to PostgreSQL `UUID` / `TIMESTAMPTZ` columns. | Switched to `buildJsonObject` omitting `id` and `created_at` so database defaults populate cleanly. | **IMPLEMENTED, NOT LIVE-VERIFIED** |
| 3 | `SyncingAmberlyRepository` | Unused `JsonArray` import. | Removed unused import. | **VERIFIED** |
| 4 | `AdminRepository` | `addSurveyQuestion`, `createAndSendCampaign`, and `replyToTicket` sent nullable/blank `id` or `created_at` fields; `delivered_count` parsing was brittle. | Switched writes to `buildJsonObject` omitting unset DB-default fields; parsed `delivered_count` with `jsonPrimitive.intOrNull ?: 0`. | **IMPLEMENTED, NOT LIVE-VERIFIED** |
| 5 | `AdminRepository` | `observeWithdrawalChanges()` lacked explicit `channelFlow` lifecycle cleanup and unique channel naming. | Rewritten with `channelFlow`, unique channel ID, `channel.subscribe()`, and `awaitClose` cancelling the collector and unsubscribing the channel. | **IMPLEMENTED, NOT LIVE-VERIFIED** |
| 6 | `SupabaseAuthRepository` | Failed PKCE deep-link callbacks had no clean handler to clear `pendingPasswordRecovery` and expose an error state. | Added `onDeepLinkFailed(error: Throwable?)` and wired `MainActivity.handleIncomingAuthIntent` `.onFailure` to it. | **IMPLEMENTED, NOT LIVE-VERIFIED** |
| 7 | `RewardsViewModel` & `MainActivity` | Authenticated Supabase user profile was not bound into `uiState.user` (showed default fallback profile); task lookup referenced `MockRepository.initialTasks`. | Added `authenticatedAccess` and `bindAuthenticatedUser(access)`; bound in `LaunchedEffect(authState)`; switched lookup to `uiState.value.tasks`; added suspend `completeTaskAndAwait`. | **VERIFIED** |
| 8 | `MainActivity` | `syncFromServer()` failures after auth state changes were silent. | Surfaced sync errors cleanly via snackbar feedback. | **VERIFIED** |
| 9 | `HelpSupportScreen` | Support ticket submission always cleared inputs and showed preview success regardless of cloud call outcome. | Converted `onSubmitSupportTicket` to `suspend (String, String) -> Result<String>`; added `isSubmitting`, `submitError`, `submittedMessage`, test tags; preserves user input and displays error banner on failure. | **VERIFIED** |
| 10 | `SurveyScreen` | Survey submit treated any callback invocation as immediate completion. | Converted `onCompleteSurvey` to `suspend (String) -> LedgerOperationResult<WalletLedgerSnapshot>`; disables navigation while submitting; shows inline error and keeps user/draft on failure or duplicate. | **VERIFIED** |
| 11 | `SettingsScreen` | Logout row did not call real Supabase sign-out when authenticated; account copy didn't distinguish cloud vs offline mode. | Wired `authState`, `onOpenAuth`, and `onSignOut`; Logout row signs out when authenticated and opens auth when signed out. | **VERIFIED** |
| 12 | `ProfileScreen`, `TaskDetailScreen`, `WithdrawScreen` | Auth errors on Profile lacked retry affordance; cloud/offline mode copy could be clearer. | Added `AuthSessionState.Error` row with retry on Profile; added `isCloudMode` banners/disclosures while keeping real-payouts-locked-off notice prominent. | **VERIFIED** |
| 13 | `AdminViewModel` | Realtime job wasn't explicitly tracked/cancelled on revocation; switching surveys/tickets retained stale detail lists; lacked `setValidationError`. | Tracked `realtimeJob: Job?` with cancel & full state reset on revocation; cleared stale questions/messages when switching items; added `setValidationError(message)`. | **VERIFIED** |
| 14 | `AdminDashboardScreen` | Zero-width top bar border; non-dismissible abrupt error/status banners; abrupt module swaps. | Removed `BorderStroke(0.dp, ...)`; wrapped banners in `AnimatedVisibility` with dismiss buttons; added `AnimatedContent` crossfade between modules. | **VERIFIED** |
| 15 | `AdminCoreModules`, `AdminOperationsModules`, `AdminGovernanceModules` | Missing empty states, missing input validations, missing edit dialogs for Tasks/Surveys/Rewards, cross-ticket reply draft bleed, narrow-phone button clipping, non-animated chart bars. | Added empty states across all 13 modules; required-field & numeric validations; edit dialogs + question type chips; ticket-scoped `replyDrafts: Map<String, String>` + Resolve/Reopen; `FlowRow` wrapping; animated bar growth; settings unavailable/retry card. | **VERIFIED** (UI logic/empty states locally; mutations **IMPLEMENTED, NOT LIVE-VERIFIED**) |
| 16 | `.github/workflows/android-ci.yml` | Relied on fragile `android-actions/setup-android@v3` without explicit SDK 36/37 and Gradle artifact preservation. | Rewrote with explicit `ANDROID_HOME`/`ANDROID_SDK_ROOT`, `sdkmanager --licenses`, `platforms;android-36`, `platforms;android-37`, `build-tools;36.0.0`, Gradle cache, `testDebugUnitTest`, `lintDebug`, `assembleDebug`, `compileReleaseKotlin`, and report/APK uploads. | **IMPLEMENTED, NOT LIVE-VERIFIED** (requires push to GitHub Actions) |

---

## 3. Security & Privacy Review

1. **Key Hygiene (`VERIFIED`):**
   - Verified via source grep across `app/src/main/`, `supabase/functions/`, and `.env.example`: zero instances of `SUPABASE_ANON_KEY`, `anonKey`, `anon_key`, embedded `sb_secret_...`, or embedded `service_role` keys exist (only explicit rejection checks and security comments in `SupabaseConfig.kt` and `.env.example`).
   - `SupabaseConfig.isValidPublishableKey` strictly accepts only `sb_publishable_...` keys (length ≥ 24) and explicitly rejects placeholders, `sb_secret_...`, and `service_role`.
   - **Important Security Notice on Client Keys:** Any `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` compiled into `BuildConfig` can be extracted via APK decompilation. This is expected for Supabase's publishable client key model; actual data isolation and authorization MUST rely strictly on PostgreSQL Row Level Security (RLS), server-side `SECURITY DEFINER` RPC role checks, and keeping `sb_secret_...` / service-role keys exclusively server-side (Edge Functions / Supabase secrets).
2. **Fail-Closed Financial Boundary (`VERIFIED`):**
   - When Supabase is configured and the user has no active session, `completeTask`, `redeemReward`, and `submitWithdrawal` fail closed without touching local Room balances.
   - Real payouts remain strictly locked off across Android UI disclosures, Edge Function (`REAL_PAYMENTS_ENABLED`), and PostgreSQL schema constraints.
3. **RBAC Enforcement (`VERIFIED` locally; `IMPLEMENTED, NOT LIVE-VERIFIED` server-side):**
   - Regular users see `admin_access_denied` when accessing Admin Dashboard; `AdminViewModel` checks permissions before module selection and resets state/cancels realtime listener on access revocation.
   - All privileged backend RPCs (`admin_review_withdrawal`, `admin_adjust_wallet_ledger`, `admin_update_user_status`, `admin_assign_staff_role`, `admin_broadcast_campaign`, `admin_review_task_submission`, `admin_review_survey_response`, `admin_get_overview_metrics`, `admin_get_analytics_series`) are checked in SQL migrations and enforce staff permission verification.
4. **Compiler Warnings (Non-Blocking Technical Debt):**
   - `:app:compileReleaseKotlin` reported minor non-fatal warnings: unused `Result` / expressions in `AdminRepository.kt` / `AdminViewModel.kt`, deprecated `RefreshFailureCause` property in `SupabaseAuthRepository.kt`, deprecated non-`AutoMirrored` icons (`Assignment`, `TrendingUp`, `ReceiptLong`), and 1 unnecessary safe call in `TasksScreen.kt`. None affect runtime correctness or security.

---

## 4. Known Non-Blocking Gaps
- **Live Supabase SQL/RLS/RPC/Edge Function execution** has not been run against a live staging project.
- **Email verification and password recovery SMTP delivery** into `amberly://auth/verify` and `amberly://auth/reset-password` has not been live-tested on a device.
- **Visual animation timing, contrast, typography, and foldable resizing** have not been inspected on an emulator/device.
- **Clean up minor compiler warnings** (deprecated icons, unused expressions) in a follow-up maintenance PR.
