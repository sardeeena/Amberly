# Amberly — End-to-End Test Report

## 1. Execution Summary

| Check | Command / Tool | Result | Status |
|---|---|---|---|
| Debug Kotlin & APK Assembly | `./gradlew :app:assembleDebug --console=plain` | Build succeeded (`app/build/outputs/apk/debug/app-debug.apk`, 29M) | **VERIFIED** |
| Release Kotlin Compilation | `./gradlew :app:compileReleaseKotlin --console=plain` | Build succeeded (0 errors; non-fatal deprecation/unused-expression warnings) | **VERIFIED** |
| JVM Unit + Robolectric + Compose UI Tests | `./gradlew :app:testDebugUnitTest --console=plain` | **62 tests, 0 failures, 0 errors, 0 skipped** across 12 suites | **VERIFIED** |
| Android Lint | `./gradlew :app:lintDebug --console=plain` | **0 errors, 65 warnings** (no security/permission errors) | **VERIFIED** |
| Key Hygiene Audit | `grep` across `app/src/main/`, `supabase/functions/`, `.env.example` | Zero leaked legacy anon keys or secret/service-role keys | **VERIFIED** |
| Live Staging Supabase E2E & Migration `20261229000500` | N/A (no staging URL/publishable key provisioned) | Not executed | **BLOCKED** |
| Real Email/SMTP PKCE Deep Link | N/A (no SMTP provider / device) | Not executed | **BLOCKED** |
| GitHub Actions CI Run Verification | N/A (no `.git` directory / remote push access in cloud container) | Previous run `52594130911` failed with Maven Central HTTP `429` downloading `nativeruntime-dist-compat-1.0.18.jar`; workflow updated locally | **BLOCKED** |
| Emulator / Device Instrumented QA | N/A (no ADB / Android Emulator in container) | Not executed | **BLOCKED** |

---

## 2. Exact Test Suite Breakdown (`:app:testDebugUnitTest`)

| Test Suite | Tests | Failures | Errors | Skipped | Focus |
|---|---:|---:|---:|---:|---|
| `com.example.AdminDashboardUiTest` | 2 | 0 | 0 | 0 | Regular-user access denial, super-admin overview KPIs & wallet tab (`w840dp` tablet) |
| `com.example.AdminRbacTest` | 5 | 0 | 0 | 0 | Role/permission matrix & module visibility gating |
| `com.example.AmberlyComposeUiTest` | 4 | 0 | 0 | 0 | 5 primary tabs, withdrawal validation, mark-all-read, currency switch to EUR |
| `com.example.AuditRegressionAndJourneyTest` | 9 | 0 | 0 | 0 | Fail-closed cloud boundary, auth binding, stale-list clear, support/survey truthfulness, real sign-out, admin error dismiss & empty states |
| `com.example.AuthDialogUiTest` | 3 | 0 | 0 | 0 | Auth & password recovery form states and error rendering |
| `com.example.ExampleRobolectricTest` | 1 | 0 | 0 | 0 | Application context smoke test |
| `com.example.ExampleUnitTest` | 1 | 0 | 0 | 0 | JVM baseline test |
| `com.example.FinancialCalculatorTest` | 12 | 0 | 0 | 0 | Exact `Long` minor-unit math, fees, min/max validation, formatting |
| `com.example.FinancialIntegrityAndSyncTest` | 11 | 0 | 0 | 0 | **NEW** — Zero cloud/local double mutation, idempotency duplicates, RPC failure isolation, timeout reconciliation, post-RPC sync failure, offline mode, cloud `simulateFailure` guard, Room status update & stale-ID sync, atomic support ticket RPC |
| `com.example.LocalRepositoryTest` | 6 | 0 | 0 | 0 | Room atomic tx, idempotency, duplicate blocking, draft persistence |
| `com.example.SupabaseAuthAndConfigTest` | 6 | 0 | 0 | 0 | Modern `sb_publishable_...` key validation, rejection of `sb_secret_`/`service_role`, deep-link classification, error mapping |
| `com.example.SurveyValidatorTest` | 2 | 0 | 0 | 0 | Per-step and full survey answer validation |
| **TOTAL** | **62** | **0** | **0** | **0** | **All passing** |

---

## 3. Financial Integrity, Sync & Support Ticket Regression Tests (`FinancialIntegrityAndSyncTest.kt`)

1. `cloud completeTask calls server RPC once and never mutates local Room directly` — **VERIFIED** (`completeTaskCalls == 1`, `spyLocalRepo.completeTaskCalls == 0`, `syncFetchCalls == 1`, authoritative Room cache updated).
2. `cloud redeemReward calls server RPC once and never mutates local Room directly` — **VERIFIED** (`redeemRewardCalls == 1`, `spyLocalRepo.redeemRewardCalls == 0`, `syncFetchCalls == 1`).
3. `cloud submitWithdrawal calls server RPC once and never mutates local Room directly` — **VERIFIED** (`withdrawalCalls == 1`, `spyLocalRepo.submitWithdrawalCalls == 0`, server `AMB-000041` preserved).
4. `duplicate server responses return DuplicateIgnored with zero local mutation` — **VERIFIED**.
5. `deterministic RPC failure never falls back to local financial mutations` — **VERIFIED** (`ValidationFailed` / `InsufficientBalance`, zero local calls, balance unchanged).
6. `timeout RPC outcome reconciles against server before returning result` — **VERIFIED** (found on server → authoritative `Success`; absent → `PendingReconciliation` with preserved `idempotencyKey`, zero local calls).
7. `sync failure after successful RPC never retries RPC or calls local mutation` — **VERIFIED** (`completeTaskCalls == 1`, `spyLocalRepo.completeTaskCalls == 0`).
8. `unconfigured offline mode still executes local Room task completion cleanly` — **VERIFIED** (`spyLocalRepo.completeTaskCalls == 1`).
9. `cloud simulateFailure requires auth and never mutates local Room or calls withdrawal RPC` — **VERIFIED** (unauth rejected; auth returns `SIM-PREVIEW` with zero Room/sequence/RPC mutation).
10. `syncFromServer updates mutable status without dropping changes and reconciles stale local id` — **VERIFIED** (`PENDING` → `APPROVED_SIMULATED`/`COMPLETED`, stale synthetic ID replaced on matching `idempotencyKey`, immutable amount & timestamp preserved, repeated sync keeps single row, `REVERSED` maps to `FAILED`).
11. `submitSupportTicket uses atomic RPC, validates inputs, fails closed on auth or RPC error` — **VERIFIED** (client validation blocks blank input, unauth fails, success returns ticket & message IDs, RPC failure propagates cleanly).

---

## 4. Android Lint Warning Breakdown (`0 errors, 65 warnings`)
- `GradleDependency`: 23 (locked versions intentionally preserved)
- `UnusedResources`: 14
- `NewerVersionAvailable`: 10 (locked versions intentionally preserved)
- `IconLauncherShape`: 5
- `IconLocation`: 5
- `ModifierParameter`: 4
- `IntentFilterUniqueDataAttributes`: 2
- `AndroidGradlePluginVersion`: 2 (locked AGP `9.1.1` intentionally preserved)

---

## 5. CI Workflow Update (`.github/workflows/android-ci.yml`)
- **Reviewed run failure:** `https://github.com/sardeeena/Amberly/actions/runs/52594130911` failed with Maven Central HTTP `429 Too Many Requests` downloading `nativeruntime-dist-compat-1.0.18.jar` during `:app:testDebugUnitTest`.
- **Changes applied:**
  - Removed `|| true` SDK error suppression on `sdkmanager --install` (kept `{ yes || true; }` solely to ignore SIGPIPE on license acceptance).
  - Explicitly verifies `platforms/android-36`, `platforms/android-37`, and `build-tools` exist on disk before building.
  - Added bounded retry/backoff (max 3 attempts: 15s, 45s) on `:app:testDebugUnitTest` triggered **strictly** by transient Maven HTTP 429/5xx/connection-reset/timeout errors (never retrying compile errors, assertion failures, or lint errors).
  - Kept Gradle cache, `:app:lintDebug`, `:app:assembleDebug`, `:app:compileReleaseKotlin`, and report/APK artifact uploads visible and fail-fast.
- **Status:** **IMPLEMENTED, NOT LIVE-VERIFIED** (commit/push and live GitHub Actions verification are **BLOCKED** in this container because no `.git` repo is present).
