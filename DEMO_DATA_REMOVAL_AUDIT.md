# Demo Data Removal Audit

## Objective
Remove all demo/sample/prototype data, fallbacks, and misleading preview strings from `app/src/main/`, and prevent re-introduction via automated checks.

## Changes Executed

### Removed from `app/src/main/`
- **Deleted** `app/src/main/java/com/example/data/MockRepository.kt` (contained `Layla Mansour`, `layla.mansour@example.com`, fake $42.80 cash / 4,280 pts balances, $25 demo withdrawal, fake tasks, rewards, transactions, notifications, and prototype FAQs).
- **Moved** test-only fixtures to `app/src/test/java/com/example/data/MockRepository.kt` (strictly scoped to unit tests; zero references in `src/main`).

### Refactored Repositories & State
- `app/src/main/java/com/example/data/local/AmberlyRepository.kt`:
  - Removed `MockRepository` import and all seeding logic (`ensureSeeded()` is now a no-op).
  - `walletFlow` returns zeroed `WalletLedgerSnapshot()` when empty.
  - `tasksFlow` returns `emptyList()` (authoritative catalog is hydrated exclusively from Supabase via `SyncingAmberlyRepository`).
  - `completeTask`, `redeemReward`, and `submitWithdrawal` fail closed with `LedgerOperationResult.ValidationFailed` without a connected backend session.
  - Preserved `saveSurveyDraft`, `clearSurveyDraft`, `markNotificationRead`, `markAllNotificationsRead`, `updateSettings`, and `clearUserCache()`.
- `app/src/main/java/com/example/ui/state/RewardsViewModel.kt`:
  - Removed `MockRepository` import.
  - `rewardsCatalogFlow` emits `emptyList()` when not in cloud mode (previously `MockRepository.initialRewards`).
  - `baseUser` uses `AppCatalogDefaults.guestProfile` when unauthenticated (previously `MockRepository.initialUser`).
- `app/src/main/java/com/example/data/remote/SyncingAmberlyRepository.kt`:
  - Removed stale comments referencing `Layla Mansour`.

### Cleaned User-Facing Strings & Comments
| File | Old Copy | New Copy |
| --- | --- | --- |
| `app/src/main/res/values/strings.xml` | `Visual prototype · No real payouts or charges` | `Powered by Amberly secure ledger · External payouts require provider activation` |
| `app/src/main/java/com/example/ui/components/CommonComponents.kt` | `Visual prototype · Sample balances only, no real payouts` | `Account data syncs securely with Amberly backend services` |
| `app/src/main/java/com/example/ui/screens/HomeScreen.kt` | `Offline preview · Local balances only, no real payouts` | `Backend unavailable · Reconnect to sync your live account balance` |
| `app/src/main/java/com/example/ui/screens/RewardsScreen.kt` | `Offline preview · Gift cards deduct points only...` / `Offline preview — no real voucher or funds are issued.` | `Backend connection required · Gift cards deduct points only...` / `Reconnect to submit this redemption.` |
| `app/src/main/java/com/example/ui/screens/WalletScreen.kt` | `Offline preview · Financial figures are local sample records only` | `Backend unavailable · Reconnect to refresh verified wallet records` |
| `app/src/main/java/com/example/ui/screens/WithdrawScreen.kt` | `Offline preview · No real transfer` | `Backend connection required to submit requests` |
| `app/src/main/java/com/example/ui/screens/SettingsScreen.kt` | `offline cache mode with local sample data` | `requires an active backend connection... Local cache contains no sample financial records.` |
| `app/src/main/java/com/example/ui/screens/AuthSheet.kt` | `Offline Local Cache Mode: ...` | `Backend configuration required: ...` |
| `app/src/main/java/com/example/domain/AdminRbac.kt` | `simulated withdrawal reviews` | `withdrawal reviews` |
| `app/src/main/java/com/example/domain/FinancialCalculator.kt` | `prototype validation` comment | `input validation` comment |

### Minor Bug Fix Found During Audit
- `app/src/main/java/com/example/ui/screens/TasksScreen.kt:323`: Fixed Kotlin operator precedence bug so `(listOf<TaskDifficulty?>(null) + TaskDifficulty.entries).forEach` properly displays the **Any** difficulty filter chip.
- Replaced deprecated `Icons.Outlined.Assignment`, `Icons.Outlined.TrendingUp`, and `Icons.Outlined.ReceiptLong` usages with `Icons.AutoMirrored.Outlined.*` in `Cards.kt`, `NotificationsScreen.kt`, `HelpSupportScreen.kt`, and `WalletScreen.kt`.

## Automated Prevention Guards
1. **Shell Guard:** `scripts/check_no_demo_data.sh` scans `app/src/main/` and fails non-zero on `MockRepository`, `Layla Mansour`, `layla.mansour@example.com`, `SIM-PREVIEW`, `Visual prototype`, `local sample data`, `sample balances only`, `prototype preview`, `Offline preview`, and (outside `SupabaseConfig.kt`'s rejection validator) `sb_secret_` and `service_role`.
2. **CI Step:** `.github/workflows/android-ci.yml` executes `bash scripts/check_no_demo_data.sh` prior to unit tests.
3. **JVM Test Guard:** `ProductionAuthFlowTest.production source set contains zero forbidden demo or secret markers` enforces the same rules on every `:app:testDebugUnitTest` run.

## Guard Execution Result
- `bash scripts/check_no_demo_data.sh` → `PASS: Zero forbidden demo or secret markers found in app/src/main.`

## Known Residual Items
- `AmberlyDatabase.kt` retains `DATABASE_NAME = "amberly_local_prototype.db"` to avoid wiping existing device cache/draft tables without an explicit filename migration. This file stores zero demo data.
