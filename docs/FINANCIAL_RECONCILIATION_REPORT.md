# Financial Reconciliation Report

## 1. Root Causes Fixed
1. **Eliminated Fabricated Balance Math:** Removed client-side optimistic point/cash delta computation in `SyncingAmberlyRepository.completeTask()`. Cached Room wallet balances are updated **only** from authoritative server sync responses.
2. **Sync Required Before Authoritative Success:** `completeTask`, `submitSurveyResponse`, `redeemReward`, and `submitWithdrawal` all require `syncFromServer()` to succeed before returning `LedgerOperationResult.Success`. If the RPC succeeded or timed out but `syncFromServer()` fails, the operation is marked `AWAITING_SYNC` / `PENDING_RECONCILIATION` and returns `LedgerOperationResult.PendingReconciliation` with the cached wallet left untouched.
3. **Durable Idempotency Across Restarts:** Added Room table `pending_operations` (`PendingOperationEntity` + `PendingOperationDao`) in `AmberlyDatabase` **version 2** via explicit `MIGRATION_1_2` (no destructive migration fallback).
4. **Reconcile-Before-Retry:** Before executing any financial RPC, `SyncingAmberlyRepository` checks `pending_operations` and queries the server (`findLedgerEntryByIdempotencyKey`, `findWithdrawalByIdempotencyKey`, `findRedemptionByIdempotencyKey`). If the server already committed the operation, it reconciles locally without re-sending the RPC.
5. **Zero Local Financial Mutation Fallback:** Removed `simulateFailure` from `AmberlyRepository`, `SyncingAmberlyRepository`, `RewardsViewModel`, and `WithdrawScreen`. Unauthenticated calls and disabled payment methods fail closed with zero Room mutations and zero RPC calls.
6. **UI Recovery Flow:** `RewardsViewModel` restores persisted active withdrawal keys on `bindAuthenticatedUser(...)` and renders `WithdrawalState.PendingReconciliation` in `WithdrawScreen` with a **Refresh & Reconcile** button (`testTag = "withdraw_reconcile_button"`).

## 2. Database Upgrade Continuity Note
- `AmberlyDatabase.kt` intentionally retains `DATABASE_NAME = "amberly_local_prototype.db"` so existing device installations cleanly execute `MIGRATION_1_2` in place instead of creating an empty new database file and losing persisted state. Rename only if a deliberate one-time migration helper is introduced.

## 3. Server-Side Authoritative Enforcement
- `supabase/migrations/20261230000700_amberly_production_completion.sql` updates `public.request_withdrawal_atomic(...)` to validate `payment_methods.enabled`, min/max withdrawal limits, and compute fees server-side.
- `platform_settings.real_payments_enabled` remains `false`.

## 4. Test Evidence
All financial tests pass in `:app:testDebugUnitTest` (89/89 total across 15 suites):
- `FinancialIntegrityAndSyncTest` (11 tests): server-only mutations, duplicate handling, deterministic failure fail-closed, timeout reconciliation, post-RPC sync outage returning `PendingReconciliation` without altering cached balance, disabled payment method rejection, and idempotent status transitions.
- `ProductionCompletionTest` (8 tests): `pending_operations` persistence across DB close/reopen, `MIGRATION_1_2` table & composite index creation, retry reconciling against server with `withdrawalCalls == 1`, payment method fee mapping, and empty enabled catalog handling.
- `FinancialCalculatorTest` (12 tests) and `ProductionReadinessTest` (9 tests).
