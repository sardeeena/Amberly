# Amberly — End-to-End Test Report

## 1. Execution Summary

| Check | Command / Tool | Result | Status |
|---|---|---|---|
| Debug Compilation | `compile_applet` | Build succeeded (0 errors) | **VERIFIED** |
| Release Kotlin Compilation | `./gradlew :app:compileReleaseKotlin` | Build succeeded (0 errors; minor non-fatal deprecation/unused-expression warnings) | **VERIFIED** |
| JVM Unit + Robolectric + Compose UI Tests | `./gradlew :app:testDebugUnitTest` | **51 tests, 0 failures, 0 errors, 0 skipped** across 11 suites | **VERIFIED** |
| Android Lint | `./gradlew :app:lintDebug` | **0 errors, 65 warnings** (no security/permission errors) | **VERIFIED** |
| Key Hygiene Audit | `grep` across `app/src/main/`, `supabase/functions/`, `.env.example` | Zero leaked legacy anon keys or secret/service-role keys | **VERIFIED** |
| Live Staging Supabase E2E | N/A (no staging URL/publishable key provisioned) | Not executed | **BLOCKED** |
| Real Email/SMTP PKCE Deep Link | N/A (no SMTP provider / device) | Not executed | **BLOCKED** |
| Emulator / Device Instrumented QA | N/A (no ADB / Android Emulator in container) | Not executed | **BLOCKED** |

---

## 2. Exact Test Suite Breakdown (`:app:testDebugUnitTest`)

| Test Suite | Tests | Failures | Errors | Skipped | Focus |
|---|---:|---:|---:|---:|---|
| `com.example.AdminDashboardUiTest` | 2 | 0 | 0 | 0 | Regular-user access denial, super-admin overview KPIs & wallet tab (`w840dp` tablet) |
| `com.example.AdminRbacTest` | 5 | 0 | 0 | 0 | Role/permission matrix & module visibility gating |
| `com.example.AmberlyComposeUiTest` | 4 | 0 | 0 | 0 | 5 primary tabs, withdrawal validation, mark-all-read, currency switch to EUR |
| `com.example.AuditRegressionAndJourneyTest` | 9 | 0 | 0 | 0 | **NEW** — Fail-closed cloud boundary, auth binding, stale-list clear, support/survey truthfulness, real sign-out, admin error dismiss & empty states |
| `com.example.AuthDialogUiTest` | 3 | 0 | 0 | 0 | Auth & password recovery form states and error rendering |
| `com.example.ExampleRobolectricTest` | 1 | 0 | 0 | 0 | Application context smoke test |
| `com.example.ExampleUnitTest` | 1 | 0 | 0 | 0 | JVM baseline test |
| `com.example.FinancialCalculatorTest` | 12 | 0 | 0 | 0 | Exact `Long` minor-unit math, fees, min/max validation, formatting |
| `com.example.LocalRepositoryTest` | 6 | 0 | 0 | 0 | Room atomic tx, idempotency, duplicate blocking, draft persistence |
| `com.example.SupabaseAuthAndConfigTest` | 6 | 0 | 0 | 0 | Modern `sb_publishable_...` key validation, rejection of `sb_secret_`/`service_role`, deep-link classification, error mapping |
| `com.example.SurveyValidatorTest` | 2 | 0 | 0 | 0 | Per-step and full survey answer validation |
| **TOTAL** | **51** | **0** | **0** | **0** | **All passing** |

---

## 3. New Regression & End-to-End Journey Tests Added (`AuditRegressionAndJourneyTest.kt`)

1. `syncing repository unconfigured mode executes local task completion cleanly` — **VERIFIED** (`Success` on `t_coffee_survey` when `client == null`).
2. `syncing repository fails closed when supabase configured without session` — **VERIFIED** (creates real `SupabaseClient` with `MemorySessionManager` and fake `sb_publishable_...` key; confirms `completeTask`, `redeemReward`, and `submitWithdrawal` all return `LedgerOperationResult.ValidationFailed` and local Room points/cash remain unchanged).
3. `rewards view model binds authenticated user and restores fallback on clear` — **VERIFIED** (collects `uiState` via `collectAsStateWithLifecycle`; verifies bound full name/initials/email and restoration on clear).
4. `rewards view model completeTaskAndAwait returns success then duplicate ignored` — **VERIFIED** (exercises suspend completion path and idempotency).
5. `admin view model enforces permissions, validation errors, clears stale threads, and resets on revocation` — **VERIFIED** (verifies permission denial on `WALLET`, `setValidationError`/`clearMessages`, clearing stale survey questions & ticket messages when switching items, and reset on access revocation).
6. `help support screen validates blank input, preserves inputs on failure, and clears on success` — **VERIFIED** (blank error banner, network failure preserves text with zero success banner, retry shows `support_success_banner`).
7. `survey screen stays on survey when submit fails and completes on success` — **VERIFIED** (failed submit stays on `survey_screen` showing inline error; retry transitions to `survey_complete_screen`).
8. `settings screen authenticated sign out invokes real callback` — **VERIFIED** (authenticated user sees `"Sign out"`, confirms dialog, invokes `onSignOut`).
9. `admin dashboard dismisses error banner and renders empty states` — **VERIFIED** (`admin_error_dismiss_button` removes banner; `users` chip renders `"No users loaded"` on empty repo).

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
- Replaced fragile `android-actions/setup-android@v3` with explicit `ANDROID_HOME`/`ANDROID_SDK_ROOT` detection, `sdkmanager --licenses`, `platforms;android-36`, `platforms;android-37`, and `build-tools;36.0.0`.
- Added Gradle cache, `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, `:app:compileReleaseKotlin`, and artifact uploads (JUnit XML reports, lint HTML report, debug APK).
- Status: **IMPLEMENTED, NOT LIVE-VERIFIED** (verify on next GitHub Actions run).
