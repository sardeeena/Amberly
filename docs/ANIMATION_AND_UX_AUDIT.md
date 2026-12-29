# Amberly — Animation & UX Audit

## Verification Environment Disclosure
- **No Android Emulator or ADB is available** in this cloud build environment.
- Therefore, **frame timing, spring feel, visual contrast, font scaling, keyboard IME insets, and real device/foldable layout transitions** are marked **IMPLEMENTED, NOT LIVE-VERIFIED** / **BLOCKED** pending manual QA on an emulator or physical device.
- Automated Compose semantics checks (display, scrollability, clickability, state transitions, banner visibility/dismissal, and empty states) are **VERIFIED** via Robolectric (`w411dp-h915dp-xxhdpi` phone and `w840dp-h900dp-xxhdpi` tablet qualifiers).

---

## 1. Implemented Animations & Transitions

| Screen / Component | Animation Mechanism | Purpose | Status |
|---|---|---|---|
| `SurveyScreen` | `AnimatedContent` (`fadeIn`/`fadeOut` `togetherWith`) | Smooth step transitions between survey questions | **IMPLEMENTED, NOT LIVE-VERIFIED** |
| `HelpSupportScreen` | `AnimatedVisibility` | Smooth reveal/collapse of FAQ answers and inline banners | **IMPLEMENTED, NOT LIVE-VERIFIED** |
| `AdminDashboardScreen` | `AnimatedVisibility` (error & status banners) | Non-jarring appearance/dismissal when tapping dismiss `IconButton`s | **VERIFIED** (DOM presence/dismissal); visual motion **IMPLEMENTED, NOT LIVE-VERIFIED** |
| `AdminDashboardScreen` | `AnimatedContent` fade transition | Smooth transitions when switching among the 13 admin modules | **IMPLEMENTED, NOT LIVE-VERIFIED** |
| `AdminCoreModules` (Surveys) | `animateContentSize()` | Smooth expansion/collapse of survey question lists | **IMPLEMENTED, NOT LIVE-VERIFIED** |
| `AdminOperationsModules` (Support) | `animateContentSize()` | Smooth expansion/collapse of support ticket threads | **IMPLEMENTED, NOT LIVE-VERIFIED** |
| `AdminGovernanceModules` (`SimpleBarChart`) | `animateFloatAsState` (360ms) | Progressive bar growth when analytics data loads or timeframe switches | **IMPLEMENTED, NOT LIVE-VERIFIED** |

---

## 2. Responsive Layout & Ergonomic Polish

| Area | Finding | Improvement Applied | Status |
|---|---|---|---|
| Admin Action Rows on Compact Phones | Dense horizontal `Row`s risked clipping/overflow on `w360dp–w411dp` phones (Users status dialog, Tasks, Surveys, Rewards, Fraud, Wallet, Support, Staff roles). | Replaced fixed `Row`s with `FlowRow` so chips and buttons wrap cleanly without truncation. | **VERIFIED** (compiled & Robolectric tests pass); visual wrapping **BLOCKED** (no emulator) |
| Admin Top Bar Hairline | `BorderStroke(0.dp, ext.border)` produced a redundant zero-width border declaration. | Removed zero-width border stroke. | **VERIFIED** |
| Adaptive Navigation | Tablet `w840dp` uses side navigation (`admin_nav_*`) while phone uses scrollable module chips (`admin_chip_*`). | Verified both `admin_nav_wallet` (`w840dp` in `AdminDashboardUiTest`) and `admin_chip_users` (`w411dp` in `AuditRegressionAndJourneyTest`). | **VERIFIED** |
| Accessibility & TestTags | Added/confirmed descriptive `testTag`s and `contentDescription`s on new error/success banners, dismiss buttons, support inputs, and sign-out controls. | Verified via Robolectric Compose assertions. | **VERIFIED** |

---

## 3. Empty, Error & Loading State Coverage

| Surface | Empty State | Error State | Loading / In-Flight State |
|---|---|---|---|
| `HelpSupportScreen` | Filtered FAQs handle topic switching | `support_error_banner` preserves typed subject & message; validates blank input | `isSubmitting` disables submit button and displays `"Submitting..."` |
| `SurveyScreen` | `"Survey questions are unavailable."` guard | Inline error keeps user on last step with draft intact on failure/duplicate | `isSubmitting` disables Previous/Next/Submit and displays `"Submitting..."` |
| `ProfileScreen` | Default fallback state when signed out | `profile_menu_auth_error` displays error message and tap-to-retry | Handled by `AuthSessionState.Checking` |
| `AdminDashboardScreen` | All 13 modules display contextual empty-state cards (e.g., `"No users loaded"`, `"No matching users"`) | Dismissible `AnimatedVisibility` error banner (`admin_error_dismiss_button`); settings unavailable/retry card when `current == null` | `isLoading` state managed cleanly on module switches, `openSurveyQuestions`, and `openTicket` |

---

## 4. Manual Device QA Checklist (Pending Emulator/Device Access)
1. Inspect `SimpleBarChart` animation, `AnimatedContent` module crossfades, and `animateContentSize()` expansions at 60/120Hz for smoothness.
2. Verify `HelpSupportScreen`, `SurveyScreen`, and `WithdrawScreen` keyboard IME inset padding on small phones (`w360dp`) and with 1.3x–1.5x system font scale.
3. Verify `FlowRow` wrapping in Admin Console dialogs and cards in both portrait and landscape orientations and foldable resize transitions.
4. Verify TalkBack focus order on banners, dismiss icons, and survey rating/choice rows.
5. Verify dark/light contrast and Warm Modern Rewards palette parity on OLED hardware.
