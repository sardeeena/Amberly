# Production Screen Traceability

All screens below operate strictly inside the authentication state machine in `MainActivity.kt` with zero demo fallback.

| Screen / Route | Auth Requirement | Primary Composable / File | Data Source | Loading / Empty / Error / Retry Handling | Local Test Coverage |
| --- | --- | --- | --- | --- | --- |
| Splash (`splash`) | `AuthSessionState.Loading` | `AmberlySplashScreen` (`SplashAndConnectionScreens.kt`) | `AuthRepository.authState` | Progress indicator & live status message while restoring session | `ProductionAuthFlowTest` |
| Backend Unavailable / Unconfigured (`backend_error`) | `UnconfiguredOffline` or `Error(isNetworkError=true)` | `BackendUnavailableScreen` (`SplashAndConnectionScreens.kt`) | `SupabaseConfig` / `AuthRepository` | Honest error message, `Retry connection` button, `Go to sign in` for network errors | `ProductionAuthFlowTest`, `AmberlyComposeUiTest` |
| Login (`login`) | `SignedOut` / non-network `Error` | `LoginScreen` (`AuthScreens.kt`) | `AuthRepository.signIn` / `resendVerificationEmail` | Validation, spinner, real error banner, password toggle, resend trigger | `ProductionAuthFlowTest` |
| Register (`register`) | `SignedOut` | `RegisterScreen` (`AuthScreens.kt`) | `AuthRepository.signUp` | Validation, terms checkbox, duplicate-email error, confirmation-pending card | `ProductionAuthFlowTest` |
| Forgot Password (`forgot_password`) | `SignedOut` | `ForgotPasswordScreen` (`AuthScreens.kt`) | `AuthRepository.sendPasswordResetEmail` | Validation, success/error banners, 60s resend cooldown | `ProductionAuthFlowTest` |
| Reset Password (`reset_password`) | `PasswordRecovery` or expired deep link | `ResetPasswordScreen` (`AuthScreens.kt`) | `AuthRepository.updatePassword` | Expired/invalid link state with `Request new link`, password validation, toggles | `ProductionAuthFlowTest` |
| Home (`home`) | `Authenticated` | `HomeScreen` (`HomeScreen.kt`) | `SyncingAmberlyRepository` + Room cache | Zero balances / empty task list when backend has no records; backend sync banner | `AmberlyComposeUiTest`, `ProductionReadinessTest` |
| Tasks (`tasks`) | `Authenticated` | `TasksScreen` (`TasksScreen.kt`) | `SyncingAmberlyRepository` | Loading indicator when syncing, empty state, working `Any` difficulty filter chip | `AmberlyComposeUiTest` |
| Task Detail (`task_detail/{taskId}`) | `Authenticated` | `TaskDetailScreen` (`TaskDetailScreen.kt`) | `RewardsUiState.tasks` | Graceful missing-task state, cloud-only completion RPC | Covered via ViewModel tests |
| Survey (`survey/{taskId}`) | `Authenticated` | `SurveyScreen` (`SurveyScreen.kt`) | `submit_survey_atomic` + Room drafts | Stays on screen on error, clears draft on success | `AuditRegressionAndJourneyTest`, `ProductionReadinessTest` |
| Rewards (`rewards`) | `Authenticated` | `RewardsScreen` (`RewardsScreen.kt`) | `SyncingAmberlyRepository.rewardsFlow` | Empty catalog when none published, atomic redemption RPC | `AmberlyComposeUiTest` |
| Wallet (`wallet`) | `Authenticated` | `WalletScreen` (`WalletScreen.kt`) | `SyncingAmberlyRepository` | Empty transaction state, zero demo fallback | `AmberlyComposeUiTest` |
| Withdraw (`withdraw`) | `Authenticated` | `WithdrawScreen` (`WithdrawScreen.kt`) | `request_withdrawal_atomic` | Input validation, hides failure simulation in cloud mode, blocks restricted accounts | `AmberlyComposeUiTest`, `ProductionReadinessTest` |
| Notifications (`notifications`) | `Authenticated` | `NotificationsScreen` (`NotificationsScreen.kt`) | `SyncingAmberlyRepository` + Room | Empty state (`No notifications here`), mark read / mark all read | `AmberlyComposeUiTest` |
| Profile (`profile`) | `Authenticated` | `ProfileScreen` (`ProfileScreen.kt`) | `AccessContext` + synced counters | Staff Admin Console link shown only when `canAccessAdmin == true`; sign-out action | `AmberlyComposeUiTest` |
| Settings (`settings`) | `Authenticated` | `SettingsScreen` (`SettingsScreen.kt`) | DataStore + `update_my_profile` / `request_account_deletion` | Sign-out confirmation clears session & Room cache, routes to Login | `AmberlyComposeUiTest`, `AuditRegressionAndJourneyTest`, `ProductionAuthFlowTest` |
| Help & Support (`help_support`) | `Authenticated` | `HelpSupportScreen` (`HelpSupportScreen.kt`) | Support ticket RPCs | Preserves inputs on error, ticket thread view/reply | `AuditRegressionAndJourneyTest`, `ProductionReadinessTest` |
| My Activity (`my_activity`) | `Authenticated` | `MyActivityScreen` (`MyActivityScreen.kt`) | `RewardsUiState` | Empty-safe activity summary | Compiles & routes cleanly |
| About (`about`) | `Authenticated` | `AboutScreen` (`AboutScreen.kt`) | `BrandConfig` | Honest cloud/backend state copy | Compiles & routes cleanly |
| Admin Console (`admin`, 13 modules) | `Authenticated` + `canAccessAdmin` | `AdminDashboardScreen` (`AdminDashboardScreen.kt`) | `SupabaseAdminRepository` | Hard RBAC gate, loading/error/empty states, dismissible banners, top-bar Logout with confirm dialog | `AdminDashboardUiTest`, `AdminRbacTest`, `AuditRegressionAndJourneyTest`, `ProductionAuthFlowTest`, `ProductionReadinessTest` |
