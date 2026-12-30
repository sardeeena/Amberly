# Authentication Implementation Report

## Summary
Amberly now enforces a strict, fail-closed authentication entry gate across both the regular user experience and the 13-module Admin Console. No protected screen or demo record is reachable without a server-verified Supabase session.

## Root Cause Found & Fixed
1. `MainActivity.kt` previously opened directly on `AppRoutes.HOME` without checking session status.
2. With placeholder `.env` credentials (`MY_SUPABASE_URL` / `MY_SUPABASE_PUBLISHABLE_KEY`), `SupabaseClientProvider.getOrNull()` returned `null` and triggered `AuthSessionState.UnconfiguredOffline`.
3. `LocalAmberlyRepository` and `RewardsViewModel` imported `MockRepository` and rendered demo data (`Layla Mansour`, $42.80 cash, 4,280 pts, sample tasks/rewards/transactions/notifications) whenever Supabase was unconfigured.

## Implemented Entry Flow & Screens
All auth screens preserve the **Warm Modern Rewards** design system (`AmberlyTheme`, `AmberlyBrandMark`, rounded surfaces, warm tonal gradients, 48.dp interactive targets, IME actions, semantic headings/live regions, and unique `testTag` identifiers).

### 1. Splash Screen (`AmberlySplashScreen`)
- File: `app/src/main/java/com/example/ui/screens/SplashAndConnectionScreens.kt`
- Displayed strictly while `AuthSessionState.Loading` is active (no hardcoded delay timer).
- `SupabaseAuthRepository` initializes `_authState` to `AuthSessionState.Loading` when Supabase is configured, transitioning once the SDK emits session status (`Authenticated`, `NotAuthenticated`, `Initializing`, or `RefreshFailure`).

### 2. Backend Unavailable / Configuration Required (`BackendUnavailableScreen`)
- File: `app/src/main/java/com/example/ui/screens/SplashAndConnectionScreens.kt`
- Shown when:
  - `AuthSessionState.UnconfiguredOffline`: missing/placeholder `SUPABASE_URL` or `SUPABASE_PUBLISHABLE_KEY`. Explains required configuration in AI Studio Secrets (`sb_publishable_...` only).
  - `AuthSessionState.Error(isNetworkError = true)`: network outage or refresh failure. Provides `Retry connection` (invoking `retryInitialization()`) and `Go to sign in`.
- Zero demo fallback.

### 3. Login Screen (`LoginScreen`)
- File: `app/src/main/java/com/example/ui/screens/AuthScreens.kt`
- Features: email input, password input with show/hide toggle, inline client validation, loading spinner, real Supabase error banners, resend verification trigger when error indicates unconfirmed email, navigation to Forgot Password and Register.
- Loads server profile and RBAC access context via `get_my_access_context` RPC; routes staff with `canAccessAdmin` directly to `AppRoutes.ADMIN` and regular users to `AppRoutes.HOME`.

### 4. Registration Screen (`RegisterScreen`)
- File: `app/src/main/java/com/example/ui/screens/AuthScreens.kt`
- Features: full name, email, password (8+ chars) with visibility toggle, confirm password with visibility toggle, Terms & Privacy acceptance checkbox, inline validation, duplicate-email detection (Supabase obfuscated empty identities handling), and a dedicated **Verify your email** pending card with resend verification support.

### 5. Forgot Password Screen (`ForgotPasswordScreen`)
- File: `app/src/main/java/com/example/ui/screens/AuthScreens.kt`
- Features: email validation, `supabase.auth.resetPasswordForEmail` targeting `amberly://auth/reset-password`, success/error banners, and a 60-second resend cooldown timer for rate-limit UX.

### 6. Reset Password Screen (`ResetPasswordScreen`)
- File: `app/src/main/java/com/example/ui/screens/AuthScreens.kt`
- Features: handles incoming recovery deep links (`amberly://auth/reset-password` via `MainActivity.handleIncomingAuthIntent`), validates active `PasswordRecovery` session, new password + confirm password with visibility toggles, `updatePassword()`, and an explicit **Recovery link expired** state with `Request new link` when the recovery link is invalid or expired.

### 7. Logout (User Settings, Profile & Admin Console)
- User Settings/Profile: existing confirmation dialog wired to `handleSignOut`.
- Admin Console (`AdminDashboardScreen.kt`): added top-bar Logout `IconButton` (`admin_logout_button`) with destructive `ConfirmActionDialog`.
- `handleSignOut`: stops Realtime subscriptions, calls `effectiveAuthRepository.signOut()`, wipes user-specific Room tables via `viewModel.clearUserSessionState()`, clears staff navigation flag, and transitions immediately to `LoginScreen`. Never modifies or deletes server-side financial ledger records.

## Security Notes
- Only `BuildConfig.SUPABASE_URL` and `BuildConfig.SUPABASE_PUBLISHABLE_KEY` (`sb_publishable_...`) are accepted by `SupabaseConfig`.
- `sb_secret_` and `service_role` tokens are explicitly rejected by `SupabaseConfig` and banned from all other files under `app/src/main/` by `scripts/check_no_demo_data.sh` and `ProductionAuthFlowTest`.
- Admin access continues to be enforced by both UI RBAC gates and backend PostgreSQL RLS/RPCs.
- Known compiler deprecation warning (non-blocking): `RefreshFailureCause` property access in `SupabaseAuthRepository.kt` lines 81 and 89 (retained pending `AuthEvent.RefreshFailure` migration in a future `supabase-kt` update).

## Verification Status Separation
- **Locally tested (JVM / Robolectric):** Yes — see `AUTHENTICATION_TEST_REPORT.md`.
- **Staging verified (live Supabase project):** Not executed — staging credentials are not present in this container.
- **Production verified:** Not executed.
