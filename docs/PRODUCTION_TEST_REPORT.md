# Amberly Production Test Report

**Date:** 2026-12-30  
**Environment:** Cloud Linux build container (no Android Emulator, no ADB, no live Supabase credentials).

## Automated Build & Verification Results

| Check | Command | Result | Status |
|---|---|---|---|
| Debug & Release Compilation | `./gradlew :app:assembleDebug :app:compileReleaseKotlin --console=plain` | Succeeded (no compiler errors) | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Unit & Robolectric Compose UI Tests | `./gradlew :app:testDebugUnitTest --console=plain` | **71 tests, 0 failed, 0 errors, 0 skipped** (37s) | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Android Lint | `./gradlew :app:lintDebug --console=plain` | **0 errors, 65 warnings** (`app/build/reports/lint-results-debug.html`) | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Live Supabase Staging Tests | Not executed (no staging URL/keys in container) | Pending staging provisioning | `EXTERNAL CONFIGURATION REQUIRED` |
| Physical Device / Emulator QA | Not executed (no ADB/emulator in container) | Pending device QA | `BLOCKED` |
| GitHub Actions CI | Not executed (no `.git` remote in container) | Pending repository push | `BLOCKED` |

## Per-Suite Test Breakdown (`testDebugUnitTest`)

| Test Suite | Tests | Failed | Errors | Skipped |
|---|---:|---:|---:|---:|
| `com.example.AdminDashboardUiTest` | 2 | 0 | 0 | 0 |
| `com.example.AdminRbacTest` | 5 | 0 | 0 | 0 |
| `com.example.AmberlyComposeUiTest` | 4 | 0 | 0 | 0 |
| `com.example.AuditRegressionAndJourneyTest` | 9 | 0 | 0 | 0 |
| `com.example.AuthDialogUiTest` | 3 | 0 | 0 | 0 |
| `com.example.ExampleRobolectricTest` | 1 | 0 | 0 | 0 |
| `com.example.ExampleUnitTest` | 1 | 0 | 0 | 0 |
| `com.example.FinancialCalculatorTest` | 12 | 0 | 0 | 0 |
| `com.example.FinancialIntegrityAndSyncTest` | 11 | 0 | 0 | 0 |
| `com.example.LocalRepositoryTest` | 6 | 0 | 0 | 0 |
| `com.example.ProductionReadinessTest` | 9 | 0 | 0 | 0 |
| `com.example.SupabaseAuthAndConfigTest` | 6 | 0 | 0 | 0 |
| `com.example.SurveyValidatorTest` | 2 | 0 | 0 | 0 |
| **TOTAL** | **71** | **0** | **0** | **0** |

## Key Cases Verified in `ProductionReadinessTest`
1. Signed-out cloud mode emits `AppCatalogDefaults.guestProfile`, zero balances, empty tasks/transactions/notifications, and never shows `Layla Mansour`.
2. `SyncingAmberlyRepository.syncFromServer()` hydrates published tasks, surveys, survey questions, rewards, platform settings, and support tickets while preserving empty server lists.
3. `submitSurveyResponse` calls `submit_survey_atomic`, clears local draft, and handles `DUPLICATE_IGNORED`.
4. `submitWithdrawal(simulateFailure = true)` is hard-blocked in cloud mode (`FinancialIntegrityAndSyncTest` also updated to verify this production contract).
5. `clearUserCache()` wipes all user-scoped Room tables (`wallet`, `transactions`, `notifications`, `redemptions`, `task_progress`, `survey_drafts`).
6. `updateProfileName`, `requestAccountDeletion`, and `replySupportTicket` validate inputs and invoke their RPCs.
7. `WithdrawScreen` hides `simulate_failure_button` in cloud mode and disables `review_withdrawal_button` when account is `RESTRICTED`.
8. `HelpSupportScreen` renders live ticket threads and loads replies via `View replies` for authenticated cloud users.
9. `AdminStaffModule` shows `+ Content Manager` and hides `+ Super Admin` from non-super-admin staff.

## Compiler Warning Note
Non-blocking compiler warnings remain in existing code (unused expression hints on Supabase `postgrest` calls returning `PostgrestResult` in `AdminRepository.kt`, deprecated `Icons.Outlined.*` icons that can migrate to `Icons.AutoMirrored`, and deprecated `createComposeRule` v1 in test files). None affect runtime safety or compilation.
