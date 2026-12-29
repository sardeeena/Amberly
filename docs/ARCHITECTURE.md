# Architecture

Amberly follows a clean, offline-first **MVVM + Repository + Pure Domain Layer** architecture with unidirectional data flow.

## Layers

1. **Domain (`com.example.domain`)**
   - Contains pure, deterministic Kotlin models and calculators with no Jetpack Compose or Android UI dependencies.
   - `MoneyCents` (`@JvmInline value class`) stores monetary values strictly in integer minor units (USD cents) to eliminate IEEE-754 floating-point drift.
   - `FinancialCalculator` implements all withdrawal fee rules, min/max checks, explicit points-to-cash conversion (`100 pts = $1.00 USD`), duplicate protection, reservation, rollback, and settlement rules.
   - `SurveyValidator` enforces required questions and response length limits.

2. **Data (`com.example.data` & `com.example.data.local`)**
   - **Room (`AmberlyDatabase`)**: Persists structured prototype records across restarts:
     - `wallet_snapshot`: Single-row ledger storing separated points and cash counters plus `withdrawalSequence`.
     - `transactions`: Unique `idempotencyKey` index prevents duplicate ledger credits/debits at the database layer.
     - `task_progress`: Lifecycle state, progress percentage, and `rewardCredited` flag per task.
     - `survey_drafts`: Persists active survey step index and answers via `SurveyDraftCodec` (`org.json`).
     - `notifications`: Unread state and notification history.
     - `redemptions`: Reward redemption history with unique `idempotencyKey`.
   - **DataStore (`DataStoreSettingsRepository`)**: Stores lightweight key-value user preferences (`currency`, `language`, `darkMode`, notification toggles, privacy toggles).
   - **Repository (`AmberlyRepository` / `LocalAmberlyRepository`)**: Single abstraction layer using atomic `database.withTransaction { ... }` blocks for all multi-table financial mutations.

3. **Presentation (`com.example.ui`)**
   - `RewardsViewModel` merges reactive Room + DataStore `Flow` streams with transient UI filter state into a single immutable `StateFlow<RewardsUiState>`.
   - Guards `completeTask`, `redeemReward`, and `confirmWithdrawal` with in-flight locks and idempotency keys so rapid double-taps cannot double-apply mutations.
   - `AdaptiveAppShell` selects `NavigationBar` (`< 600dp`), `NavigationRail` (`600–839dp`), or collapsible left sidebar (`>= 840dp`) via `BoxWithConstraints`.
   - Navigation Compose manages all 13 routes cleanly with `saveState`/`restoreState` across the 5 primary tabs.

## Financial Accounting Rules

| Operation | Points Effect | Cash Effect | Notes |
|---|---|---|---|
| `POINTS_ONLY` task completed | `+available`, `+lifetime` | Unchanged | Strictly separated |
| `CASH_ONLY` task completed | Unchanged | `+available`, `+lifetime` | Strictly separated |
| `POINTS_AND_CASH` task completed | `+available`, `+lifetime` | `+available`, `+lifetime` | Explicit dual grant |
| Gift card / promo redemption | `-available`, `+redeemed` | Unchanged | Never creates cash |
| Cash conversion (`100 pts = $1`) | `-available`, `+redeemed` | `+available`, `+lifetime` | Explicit conversion |
| Withdrawal requested | Unchanged | `-(amount + fee)` → `+pending` | Fee counted once |
| Withdrawal failed | Unchanged | Restores `+(amount + fee)` | Zero net deduction |
| Withdrawal settled | Unchanged | `pending` → `completed` | No second charge |
