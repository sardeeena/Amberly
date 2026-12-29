# Amberly — Release Readiness Report

## Release Verdict
**CONDITIONAL GO FOR STAGING / INTERNAL QA — NOT YET READY FOR LIVE PRODUCTION LAUNCH**

Local code quality, architecture, security guardrails, offline caching, fail-closed cloud boundaries, RBAC logic, compilation, Android Lint (0 errors), and all 51 automated unit/Robolectric/Compose UI tests pass. However, Amberly **must not** be promoted to live production until live staging Supabase E2E verification, SMTP deep-link email testing, and physical device/emulator visual QA are executed and signed off.

---

## 1. Readiness Gate Matrix

| Gate | Requirement | Current State | Status |
|---|---|---|---|
| Build & Release Kotlin Compile | `compile_applet` and `:app:compileReleaseKotlin` succeed | 0 errors (minor non-fatal warnings only) | **VERIFIED** |
| Automated Test Suite | All unit, Robolectric, and Compose UI tests pass | 51/51 passed, 0 failed, 0 skipped | **VERIFIED** |
| Android Lint | 0 errors | 0 errors, 65 warnings | **VERIFIED** |
| Supabase Key Modernization | Only `SUPABASE_PUBLISHABLE_KEY` (`sb_publishable_...`); zero legacy anon/secret/service-role keys in client | Confirmed via grep and strict validator tests | **VERIFIED** |
| Fail-Closed Financial Guardrail | No silent local mutations when Supabase is configured without an active session | Covered by automated fail-closed test | **VERIFIED** |
| Simulated-Only Payout Lock | Real payouts disabled across UI, Edge Function, and DB constraint | Confirmed in code & migrations | **VERIFIED** |
| CI Workflow | Reproducible GitHub Actions SDK 36/37 build, test, lint, and artifacts | Updated `.github/workflows/android-ci.yml` | **IMPLEMENTED, NOT LIVE-VERIFIED** |
| Staging Supabase Backend E2E | Execute migrations, seed, RLS negative tests, all RPCs, Realtime, Storage, and Edge Function against staging | Not run (no staging creds in container) | **BLOCKED** |
| SMTP Auth Deep-Link E2E | Register → verify email (`amberly://auth/verify`) → reset password (`amberly://auth/reset-password`) → session refresh on device | Not run (no SMTP/device in container) | **BLOCKED** |
| Visual / Accessibility Device QA | Verify animations, `FlowRow` wrapping, IME insets, font scaling, and TalkBack on emulator/physical device | Not run (no emulator/ADB in container) | **BLOCKED** |

---

## 2. Exact Launch Checklist (Required Before Live Production)

### A. Staging Supabase & Security Sign-Off
1. Provision a dedicated staging Supabase project (do **not** test against production).
2. Configure `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` (`sb_publishable_...`) in AI Studio Secrets / CI secrets only. Remember: client keys are public via APK decompilation, so security relies on RLS + RPC RBAC.
3. Apply migrations in order (`supabase/migrations/*.sql`), run `supabase/seed.sql`, and deploy `admin-payout-simulator` Edge Function with `REAL_PAYMENTS_ENABLED=false`.
4. Execute negative RLS tests: regular user cannot read/mutate another user's wallet, ledger, tickets, or call any `admin_*` RPC.
5. Verify live E2E flows: task completion (`complete_task_atomic`), survey submission (`submit_survey_atomic`), reward redemption (`redeem_reward_atomic`), simulated withdrawal (`request_withdrawal_atomic`), duplicate idempotency blocking, support ticket insert + admin reply (`buildJsonObject` DB defaults), campaign broadcast (`delivered_count`), and `observeWithdrawalChanges()` Realtime updates.

### B. Authentication & Deep-Link Sign-Off
1. Configure Supabase Auth URL allowlist with `amberly://auth/reset-password` and `amberly://auth/verify`.
2. Configure production SMTP provider (rate limits, SPF/DKIM/DMARC).
3. Test full registration, verification link cold/warm start, password recovery, invalid/expired link error handling (`onDeepLinkFailed`), token refresh, and sign-out across app restarts on a physical Android device.

### C. CI, Device QA & Minor Maintenance
1. Push branch to GitHub and verify `.github/workflows/android-ci.yml` passes cleanly and uploads JUnit, lint HTML, and debug APK artifacts.
2. Run the manual QA checklist in `docs/ANIMATION_AND_UX_AUDIT.md` on a compact phone (`w360dp`), standard phone (`w411dp`), and tablet/foldable (`w840dp+`).
3. Optional follow-up PR: resolve non-blocking compiler warnings (deprecated `AutoMirrored` icons, unused `Result` expressions in `AdminRepository.kt` / `AdminViewModel.kt`, deprecated `RefreshFailureCause` property, and unused safe call in `TasksScreen.kt`), and trim unused drawable resources flagged by Lint.
4. Keep signing keys (`debug.keystore` / release keystore) outside source control and verify release ProGuard/R8 shrinking before Play Console upload.
