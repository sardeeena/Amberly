# Testing Strategy & Coverage

Amberly uses fast local JVM tests and Robolectric (`@Config(sdk = [36])`) so the full suite runs reliably without requiring an emulator or ADB.

## Test Suites

1. **`FinancialCalculatorTest.kt` (Pure JVM Unit Tests)**
   - Exact decimal parsing & rejection of invalid inputs (`""`, `"abc"`, `"-5.00"`, `"12.345"`, overflow).
   - Integer minor-unit `MoneyCents` arithmetic.
   - Conditional Bank transfer fee rule (`$0.50` under `$25.00`, `$0.00` at/above `$25.00`).
   - Withdrawal min, max, and insufficient balance (including fee).
   - Strict separation: `POINTS_ONLY` never creates cash; `CASH_ONLY` never creates points; `POINTS_AND_CASH` grants both.
   - Duplicate task completion blocked.
   - Gift card redemption deducts points only (cash unchanged).
   - Cash conversion (`100 pts = $1.00 USD`) deducts points and credits cash.
   - Insufficient points and duplicate redemptions blocked.
   - Pending withdrawal reservation, failed rollback (zero permanent deduction), and settlement without double-charging fees.
   - Multi-currency formatting (`USD`, `EUR`, `GBP`, `AED`) and deterministic `AMB-*` reference codes.

2. **`SurveyValidatorTest.kt` (Robolectric Unit Tests)**
   - Required single-choice, multi-choice, and 1–5 rating validation.
   - Optional short text and 500-character ceiling.
   - `SurveyDraftCodec` round-trip encoding/decoding of all answer types.

3. **`LocalRepositoryTest.kt` (Room + DataStore Integration Tests)**
   - Idempotent database seeding.
   - Atomic task completion with duplicate blocking.
   - Gift card vs cash redemption separation and duplicate blocking.
   - Withdrawal reservation, idempotency key blocking, and clean failure rollback persisted in Room.
   - Survey draft save, reload, and automatic deletion after completion.
   - Notifications read state and DataStore preference persistence (`currency`, `darkMode`).

4. **`AmberlyComposeUiTest.kt` (Robolectric Compose UI Tests)**
   - All 5 bottom navigation tabs render their screens.
   - Withdraw screen validates amounts below minimum and shows prototype message.
   - Notifications screen marks all items as read (`All caught up`).
   - Settings screen opens currency picker and switches to `EUR`.

## Running Tests

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew :app:assembleDebug
```

## Latest Verification Results

- **Unit & Robolectric Tests (`:app:testDebugUnitTest`):** `26/26` passed (`0` failed, `0` errors, `0` skipped)
  - `FinancialCalculatorTest`: `12/12` passed
  - `LocalRepositoryTest`: `6/6` passed
  - `AmberlyComposeUiTest`: `4/4` passed (`w411dp-h915dp-xxhdpi`, SDK 36)
  - `SurveyValidatorTest`: `2/2` passed
  - `ExampleRobolectricTest`: `1/1` passed
  - `ExampleUnitTest`: `1/1` passed
- **Android Lint (`:app:lintDebug`):** `0` errors; non-version warnings limited to `UnusedResources` (14 localized string entries reserved in `strings.xml`), `IconLauncherShape` (5 raster PNGs), `IconLocation` (5 densityless JPEGs in `res/drawable/`), and `ModifierParameter` (4 helper signatures). `RedundantLabel` in `AndroidManifest.xml` was fixed.
- **Debug APK (`:app:assembleDebug`):** `BUILD SUCCESSFUL` (`app/build/outputs/apk/debug/app-debug.apk`, 25 MB).
- **Release APK (`:app:assembleRelease`):** Not run (signing environment variables `STORE_PASSWORD` and `KEY_PASSWORD` are not configured in this environment).

