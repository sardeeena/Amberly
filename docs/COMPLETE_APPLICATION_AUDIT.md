# Amberly — Complete Application Audit

**Repository:** `https://github.com/sardeeena/Amberly`  
**Audit Baseline Commit:** `447321170ee7a9841a166268f4d32ee43f55c0fa`  
**Correction Review Commit:** `93c0c9374da6c787ab6f5adda65d4484264386e6`  
**Scope:** End-to-end audit and follow-up financial integrity, Supabase consistency, atomic support ticket, withdrawal simulation, and CI reliability corrections across all user screens, 13 Admin Console modules, Room + DataStore cache, migrations/RPCs, and GitHub Actions CI.

## Classification Legend
- **VERIFIED** — Directly executed and confirmed locally (compilation, automated tests, lint, debug APK assembly, static checks).
- **IMPLEMENTED, NOT LIVE-VERIFIED** — Code/SQL migration exists, but live execution against a provisioned Supabase staging instance, SMTP provider, GitHub Actions, or physical device has not occurred.
- **PARTIALLY VERIFIED** — Only some scenarios were executed/tested.
- **BLOCKED** — Verification could not be completed in this environment (reason stated explicitly).
- **NOT APPLICABLE** — Genuinely irrelevant / excluded by project constraints (e.g., real payment processing).

---

## 1. Executive Summary

Amberly's Kotlin/Jetpack Compose client, Warm Modern Rewards design system, Room/DataStore offline cache, Supabase Kotlin SDK (`3.9.0`) modern publishable-key integration (`SUPABASE_PUBLISHABLE_KEY` / `sb_publishable_...`), PKCE deep-link auth flow, PostgreSQL atomic RPCs, and 13-module Admin Console were audited across two passes.

**Follow-up correction pass (post-`93c0c9374da6c787ab6f5adda65d4484264386e6`) confirmed and resolved 5 high-priority findings:**
1. **Cloud/local double financial mutation (`SyncingAmberlyRepository.kt`):** Eliminated calls to `local.completeTask`, `local.redeemReward`, and `local.submitWithdrawal` after successful server RPCs; added `AmberlyRemoteDataSource` seam, response-status validation, and `PendingReconciliation` timeout handling.
2. **Stale Room transaction synchronization (`SyncingAmberlyRepository.kt`, `AmberlyDaos.kt`):** Replaced `insertIgnore` with idempotent mutable-field updates (`updateMutableFields`) for matching server IDs, atomic stale-row replacement on matching `idempotencyKey`, microsecond-safe ISO-8601 UTC parsing, `REVERSED`/`APPROVED_SIMULATED` status mapping, and `reward_redemptions` sync.
3. **Non-atomic support ticket creation (`20261229000500_amberly_support_ticket_rpc.sql`, `SyncingAmberlyRepository.kt`):** Replaced separate PostgREST inserts with transactional `create_support_ticket_atomic` RPC so orphaned empty tickets cannot occur.
4. **Cloud simulated withdrawal guard (`SyncingAmberlyRepository.kt`):** Enforced authentication check even when `simulateFailure = true` in cloud mode and returned a non-mutating `SIM-PREVIEW` failure preview without writing to Room or calling withdrawal RPCs.
5. **CI reliability (`.github/workflows/android-ci.yml`):** Removed `|| true` SDK install error suppression, added explicit `platforms/android-36`, `platforms/android-37`, and `build-tools` existence checks, and added bounded exponential-backoff retry (3 attempts: 15s, 45s) strictly for transient Maven HTTP 429/5xx/network errors (never retrying compile/test/lint failures).

- **Debug/Release Kotlin Compilation:** **VERIFIED** (0 errors)
- **Debug APK Assembly (`:app:assembleDebug`):** **VERIFIED** (`app/build/outputs/apk/debug/app-debug.apk`, 29M)
- **Automated Tests (`:app:testDebugUnitTest`):** **VERIFIED** (**62 tests, 0 failures, 0 errors, 0 skipped** across 12 suites)
- **Android Lint (`:app:lintDebug`):** **VERIFIED** (0 errors, 65 warnings — locked dependency update hints, unused resources, launcher icon hints, 4 `ModifierParameter`, 2 `IntentFilterUniqueDataAttributes`)
- **Live Staging Supabase / RPC Deployment / SMTP:** **BLOCKED** (no staging credentials or SMTP in container)
- **GitHub Push / Live CI Run Verification:** **BLOCKED** (no `.git` repository inside this cloud build container; push via AI Studio GitHub panel to trigger Actions)
- **Visual Device/Emulator QA:** **BLOCKED** (no Android Emulator or ADB available in container)

---

## 2. Defects Found & Fixed

| # | Area | Defect Found | Fix Implemented | Status |
|---|---|---|---|---|
| 1 | `SyncingAmberlyRepository` | `completeTask`, `redeemReward`, and `submitWithdrawal` fell back silently to local Room mutations when unauthenticated, AND still executed `local.*` after successful server RPCs (causing duplicate/divergent Room rows). | Removed all post-RPC `local.*` financial mutations in cloud mode; fail closed when unauthenticated; validate RPC response status; add `PendingReconciliation` + idempotency-key reconciliation on timeout/uncertain errors; sync failure after RPC success never retries RPC. | **VERIFIED** (11 tests in `FinancialIntegrityAndSyncTest`) |
| 2 | `SyncingAmberlyRepository` & `AmberlyDaos` | `syncFromServer()` used `insertIgnore` (dropping later status/subtitle updates) and synthetic `now - idx` timestamps; missing `idempotencyKey` on redemption/withdrawal DTOs. | Added `getById`, `getByIdempotencyKey`, `updateMutableFields`, `deleteById` on `TransactionDao` and `getByIdempotencyKey`/`upsert`/`deleteById` on `RedemptionDao`; added `idempotencyKey` to `RewardRedemptionDto` and `WithdrawalRequestDto`; normalized PostgreSQL microseconds; reconciled stale synthetic IDs safely inside `withTransaction`. | **VERIFIED** locally; live server sync **IMPLEMENTED, NOT LIVE-VERIFIED** |
| 3 | `SyncingAmberlyRepository` & `20261229000500_amberly_support_ticket_rpc.sql` | `submitSupportTicket` performed two separate inserts (`support_tickets` then `support_messages`), risking orphaned empty tickets on second-insert failure. | Added sequential migration `20261229000500_amberly_support_ticket_rpc.sql` defining transactional `create_support_ticket_atomic` RPC (never touched historical migrations `000100`–`000400`) and switched repository to call it. | **VERIFIED** client contract; SQL RPC **IMPLEMENTED, NOT LIVE-VERIFIED** |
| 4 | `SyncingAmberlyRepository` (`simulateFailure`) | When `client != null` and `simulateFailure = true`, auth check was skipped and `local.submitWithdrawal(..., simulateFailure = true)` mutated Room transactions and `withdrawalSequence`. | Enforced authentication first in cloud mode and returned non-mutating `SIM-PREVIEW` preview result without touching Room balances, ledger rows, sequence counter, or server RPCs. | **VERIFIED** |
| 5 | `AdminRepository` | `addSurveyQuestion`, `createAndSendCampaign`, and `replyToTicket` sent nullable/blank `id` or `created_at` fields; `delivered_count` parsing was brittle. | Switched writes to `buildJsonObject` omitting unset DB-default fields; parsed `delivered_count` with `jsonPrimitive.intOrNull ?: 0`. | **IMPLEMENTED, NOT LIVE-VERIFIED** |
| 6 | `AdminRepository` | `observeWithdrawalChanges()` lacked explicit `channelFlow` lifecycle cleanup and unique channel naming. | Rewritten with `channelFlow`, unique channel ID, `channel.subscribe()`, and `awaitClose` cancelling the collector and unsubscribing the channel. | **IMPLEMENTED, NOT LIVE-VERIFIED** |
| 7 | `SupabaseAuthRepository` | Failed PKCE deep-link callbacks had no clean handler to clear `pendingPasswordRecovery` and expose an error state. | Added `onDeepLinkFailed(error: Throwable?)` and wired `MainActivity.handleIncomingAuthIntent` `.onFailure` to it. | **IMPLEMENTED, NOT LIVE-VERIFIED** |
| 8 | `RewardsViewModel` & `MainActivity` | Authenticated Supabase user profile was not bound into `uiState.user`; task lookup used `MockRepository.initialTasks`; `PendingReconciliation` had no state handling. | Added `authenticatedAccess` and `bindAuthenticatedUser(access)`; switched lookup to `uiState.value.tasks`; added `completeTaskAndAwait`; handled `PendingReconciliation` preserving `activeWithdrawalKey`. | **VERIFIED** |
| 9 | `MainActivity` | `syncFromServer()` failures after auth state changes were silent. | Surfaced sync errors cleanly via snackbar feedback. | **VERIFIED** |
| 10 | `HelpSupportScreen` | Support ticket submission always cleared inputs and showed preview success regardless of cloud call outcome. | Converted `onSubmitSupportTicket` to `suspend (String, String) -> Result<String>`; preserves user input and displays error banner on failure. | **VERIFIED** |
| 11 | `SurveyScreen` | Survey submit treated any callback invocation as immediate completion. | Converted `onCompleteSurvey` to `suspend (String) -> LedgerOperationResult<WalletLedgerSnapshot>`; handles `PendingReconciliation`, failures, and duplicates inline without leaving draft. | **VERIFIED** |
| 12 | `SettingsScreen` | Logout row did not call real Supabase sign-out when authenticated. | Wired `authState`, `onOpenAuth`, and `onSignOut`; Logout row signs out when authenticated and opens auth when signed out. | **VERIFIED** |
| 13 | `ProfileScreen`, `TaskDetailScreen`, `WithdrawScreen` | Auth errors on Profile lacked retry affordance; cloud/offline mode copy could be clearer. | Added `AuthSessionState.Error` row with retry on Profile; added `isCloudMode` banners/disclosures while keeping real-payouts-locked-off notice prominent. | **VERIFIED** |
| 14 | `AdminViewModel` | Realtime job wasn't explicitly tracked/cancelled on revocation; switching surveys/tickets retained stale detail lists. | Tracked `realtimeJob: Job?` with cancel & full state reset on revocation; cleared stale questions/messages when switching items; added `setValidationError(message)`. | **VERIFIED** |
| 15 | `AdminDashboardScreen` & Admin Modules | Missing empty states, missing input validations, missing edit dialogs, cross-ticket reply draft bleed, narrow-phone button clipping, non-animated chart bars. | Added empty states across all 13 modules; validations; edit dialogs + question type chips; ticket-scoped `replyDrafts` + Resolve/Reopen; `FlowRow` wrapping; animated bar growth; settings unavailable/retry card; dismissible banners. | **VERIFIED** (UI logic/empty states locally; mutations **IMPLEMENTED, NOT LIVE-VERIFIED**) |
| 16 | `.github/workflows/android-ci.yml` | Suppressed SDK installation failures with `|| true` and failed on transient Maven Central HTTP `429 Too Many Requests` (`nativeruntime-dist-compat-1.0.18.jar` in run `52594130911`). | Removed `|| true` error suppression (only `{ yes || true; }` for SIGPIPE), asserted `platforms/android-36`, `platforms/android-37`, and `build-tools`, added bounded exponential-backoff retry (3 attempts: 15s, 45s) strictly for transient Maven 429/5xx/network errors, preserved Gradle caching and artifact uploads. | **IMPLEMENTED, NOT LIVE-VERIFIED** (cannot push/trigger Actions from container) |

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
