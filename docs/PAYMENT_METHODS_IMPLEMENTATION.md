# Payment Methods Implementation

## 1. Architecture
Payment methods are now database-managed via `public.payment_methods` (created in `supabase/migrations/20261230000700_amberly_production_completion.sql`) rather than hardcoded exclusively in client code.

- **Real payouts remain disabled:** `platform_settings.real_payments_enabled = false`.
- **Database fields (`PaymentMethodDto`):** `id`, `display_name`, `description`, `processing_time`, `currency`, `enabled`, `flat_fee_cents`, `under_threshold_cents`, `under_threshold_fee_cents`, `min_withdrawal_cents`, `max_withdrawal_cents`, `sort_order`, `icon_key`, `updated_at`.
- **RLS:** Regular users can read only enabled methods (`payment_methods_read_enabled`); authorized admins manage rows (`payment_methods_admin_manage`).

## 2. Server-Side Validation & Fee Computation
`public.request_withdrawal_atomic(...)` in `20261230000700` validates:
- Method exists and `enabled = true`.
- Requested amount is within method and platform min/max bounds.
- Fee is computed authoritatively on the server from `flat_fee_cents` or `under_threshold_cents` / `under_threshold_fee_cents` (client fee displays are informational only).

## 3. Android Client & Admin Console
- `Models.kt`: `PaymentMethod` includes `currency` and `enabled`.
- `SyncingAmberlyRepository`: loads enabled payment methods via `fetchPaymentMethods()` / `fetchSyncPayload()`, surfaces errors via `paymentMethodsErrorFlow`, and fails closed if `submitWithdrawal(...)` receives a disabled method (`!method.enabled`).
- `RewardsViewModel`: uses nullable `selectedPaymentMethod: PaymentMethod?` so an empty enabled catalog never crashes.
- `WithdrawScreen`: displays errors cleanly, disables submission when no enabled method is available, and removes all `simulateFailure` controls.
- `AdminRepository` / `AdminViewModel` / `AdminGovernanceModules`: adds `listPaymentMethods()`, `upsertPaymentMethod()`, and a **Payment Method Catalog** editor inside the Admin Settings module.

## 4. Verification
- `ProductionCompletionTest`: verifies `PaymentMethodDto.toDomain()` fee-label mapping, `FinancialCalculator.calculateWithdrawalFeeCents`, disabled method exclusion, and empty enabled catalog handling in `RewardsViewModel`.
- `ProductionReadinessTest` & `FinancialIntegrityAndSyncTest`: verify disabled payment methods fail closed with `0` RPC calls and `0` Room mutations.
