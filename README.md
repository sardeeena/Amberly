# Amberly

Amberly is a consumer rewards, tasks, surveys, and wallet Android prototype built with **Kotlin** and **Jetpack Compose**, following the **Warm Modern Rewards** visual identity.

> **Prototype notice:** Amberly runs strictly offline on local device storage (**Room** + **DataStore**). No production backend, authentication, payment gateway, or real financial transfers are connected. All balances, rewards, and payouts are simulated sample records.

## Key Features

- **Home:** Editorial cash balance card, separate points summary, quick category shortcuts, featured picks, next reward milestone, recommended opportunities, and recent activity.
- **Tasks & Surveys:** Search, category filters (`All`, `Surveys`, `Tasks`, `Offers`, `Games`, `Challenges`), sort/difficulty sheet, and full lifecycle badges (`Available`, `Started`, `In progress`, `Submitted`, `Under review`, `Approved`, `Rejected`, `Completed`, `Limited spots`).
- **Multi-Step Surveys:** Single-choice, multi-choice, 1–5 rating scale, and open feedback questions with required-question validation, exit confirmation, and persistent local drafts in Room.
- **Rewards Center:** Separate points balance (`100 pts = $1.00 USD`), gift cards (deduct points only), cash conversions (explicit points → cash rule), promotions, milestone tracker, and redemption history.
- **Wallet:** Clear separation between **Cash** (`available`, `pending`, `lifetime`, `fees`, `completed/pending/failed withdrawals`) and **Points** (`available`, `pending`, `lifetime`, `redeemed`), plus filterable transaction ledger.
- **Withdraw Funds:** Method selection (`PayPal`, `Bank transfer`, `Gift cards`, `Prepaid virtual card`), min/max validation, conditional fee rules, 2-step confirmation dialog, pending state, simulated failure rollback, retry flow, and duplicate-submission protection.
- **Profile, Notifications, Settings & Support:** Persistent currency (`USD`, `EUR`, `GBP`, `AED`), language, dark theme preview, notification preferences, mark-all-read inbox, FAQ accordion, and prototype contact form.
- **Adaptive Navigation:** Fixed bottom bar on phones (`< 600dp`), `NavigationRail` on foldables/tablets (`600–839dp`), and collapsible left sidebar + top header on expanded windows (`>= 840dp`).

## Technology Stack

- Kotlin `2.4.21` · Android Gradle Plugin `9.1.1` · Gradle `9.3.1`
- Jetpack Compose BOM `2026.06.01` · Material 3 · Navigation Compose `2.8.9`
- Room `2.7.0` (via KSP `2.3.14`) · DataStore Preferences `1.1.7`
- Coil `2.7.0` · Bundled `Plus Jakarta Sans` & `Inter` `.ttf` fonts
- JUnit 4 · Robolectric `4.16.1` (`@Config(sdk = [36])`) · Compose UI Test

See [`docs/DEPENDENCY_AUDIT.md`](docs/DEPENDENCY_AUDIT.md) for the verified comparison against latest upstream stable releases and compatibility rationale.

## Project Structure

```text
app/src/main/java/com/example/
├── MainActivity.kt              # Edge-to-edge entry point & Navigation Compose graph
├── domain/                      # Pure business logic (zero UI dependencies)
│   ├── FinancialModels.kt       # MoneyCents, RewardGrantType, TaskAvailability, LedgerSnapshot
│   ├── FinancialCalculator.kt   # Exact cents/BigDecimal math & idempotent ledger rules
│   └── SurveyValidator.kt       # Multi-step survey validation & draft model
├── data/
│   ├── Models.kt                # App domain models & CurrencyFormatter facade
│   ├── MockRepository.kt        # Local seed catalog & sample records
│   └── local/                   # Room entities/DAOs/DB, DataStore settings, Repository
└── ui/
    ├── theme/                   # Centralized Warm Modern Rewards Color/Type/Shape/Theme
    ├── navigation/              # Routes & AdaptiveAppShell
    ├── components/              # Reusable UI library (Cards, Chips, Badges, Dialogs)
    ├── state/                   # RewardsViewModel & RewardsUiState
    └── screens/                 # All 13 screens
```

## Build & Test

```bash
# Run unit & Robolectric integration/UI tests
./gradlew :app:testDebugUnitTest

# Build debug APK
./gradlew :app:assembleDebug

# Run Android Lint
./gradlew :app:lintDebug
```

## Documentation

- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
- [`docs/DESIGN_SYSTEM.md`](docs/DESIGN_SYSTEM.md)
- [`docs/DEPENDENCY_AUDIT.md`](docs/DEPENDENCY_AUDIT.md)
- [`docs/TESTING.md`](docs/TESTING.md)
- [`docs/SECURITY.md`](docs/SECURITY.md)
- [`docs/ROADMAP.md`](docs/ROADMAP.md)
