# Amberly — Release Readiness Report

## Release Verdict
**CONDITIONAL GO FOR STAGING / INTERNAL QA — NOT YET READY FOR LIVE PRODUCTION LAUNCH**

Following the post-`93c0c9374da6c787ab6f5adda65d4484264386e6` correction pass, local financial integrity (zero cloud/local double mutation), timeout reconciliation, authoritative Room sync updates, non-mutating cloud failure previews, transactional support ticket RPC migration, Android Lint (0 errors), Debug APK assembly, Release Kotlin compilation, and **62/62** automated tests are all **VERIFIED**. Amberly **must not** be promoted to live production until migration `20261229000500` is applied and tested on staging Supabase, live SMTP deep links are exercised on a device, a GitHub Actions CI run passes cleanly, and manual visual/accessibility QA is signed off.

---

## 1. Readiness Gate Matrix

| Gate | Requirement | Current State | Status |
|---|---|---|---|
| Debug APK & Release Kotlin Compile | `:app:assembleDebug` and `:app:compileReleaseKotlin` succeed | Both succeeded (0 errors; 29M debug APK) | **VERIFIED** |
| Automated Test Suite | All unit, Robolectric, Compose UI, and financial integrity tests pass | **62/62 passed**, 0 failed, 0 skipped (12 suites) | **VERIFIED** |
| Android Lint | 0 errors | 0 errors, 65 warnings | **VERIFIED** |
| Cloud/Local Financial Integrity | No double mutation after RPC; fail closed on errors/unauth; timeout reconciliation | Covered by 11 tests in `FinancialIntegrityAndSyncTest` | **VERIFIED** |
| Authoritative Room Sync | Status updates (`PENDING` → `COMPLETED`/`FAILED`/`REVERSED`) never dropped; stale synthetic IDs reconciled | Verified in `FinancialIntegrityAndSyncTest` | **VERIFIED** locally; live sync **IMPLEMENTED, NOT LIVE-VERIFIED** |
| Atomic Support Ticket Creation | Sequential migration `20261229000500_amberly_support_ticket_rpc.sql` | Client RPC call verified; SQL migration **not yet deployed to staging** | **IMPLEMENTED, NOT LIVE-VERIFIED** |
| Supabase Key Modernization | Only `SUPABASE_PUBLISHABLE_KEY` (`sb_publishable_...`); zero legacy anon/secret/service-role keys in client | Confirmed via grep and strict validator tests | **VERIFIED** |
| Simulated-Only Payout Lock | Real payouts disabled across UI, Edge Function, and DB constraint; cloud `simulateFailure` requires auth and never mutates Room | Verified in code & tests | **VERIFIED** |
| CI Workflow Reliability | No hidden SDK install errors; bounded retry for transient Maven 429/5xx only | `.github/workflows/android-ci.yml` updated; cannot push/verify Actions from container | **BLOCKED** |
| Staging Supabase Backend E2E | Apply migrations including `20261229000500`, run RLS negative tests, RPCs, Realtime, Storage, Edge Function | No staging credentials in container | **BLOCKED** |
| SMTP Auth Deep-Link E2E | Register → verify email (`amberly://auth/verify`) → reset password (`amberly://auth/reset-password`) → session refresh on device | No SMTP/device in container | **BLOCKED** |
| Visual / Accessibility Device QA | Verify animations, `FlowRow` wrapping, IME insets, font scaling, and TalkBack on emulator/physical device | No emulator/ADB in container | **BLOCKED** |

---

## 2. Exact Launch Checklist (Required Before Live Production)

### A. Staging Supabase Deployment & Verification
1. Provision or select a dedicated **staging** Supabase project (do **not** run against production).
2. Configure `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` (`sb_publishable_...`) in AI Studio Secrets / CI secrets only. Remember: client keys are extractable via APK decompilation, so real security depends on PostgreSQL RLS + `SECURITY DEFINER` RPC RBAC.
3. Apply migrations sequentially, **including the new `supabase/migrations/20261229000500_amberly_support_ticket_rpc.sql`** (do **not** edit historical migrations `000100`–`000400`).
4. Run `supabase/seed.sql` and deploy `admin-payout-simulator` Edge Function with `REAL_PAYMENTS_ENABLED=false`.
5. Execute negative RLS & authorization tests: unauthenticated and non-owner calls to `create_support_ticket_atomic` and all `admin_*` RPCs must fail cleanly; verify forced rollback leaves zero empty tickets.
6. Verify live E2E flows: `complete_task_atomic`, `submit_survey_atomic`, `redeem_reward_atomic`, `request_withdrawal_atomic`, duplicate idempotency blocking, `syncFromServer()` status transitions (`PENDING` → `APPROVED_SIMULATED`/`REJECTED`), `create_support_ticket_atomic`, campaign broadcast, and `observeWithdrawalChanges()` Realtime updates.

### B. Push & Verify GitHub Actions CI
1. Sync/push workspace changes to `https://github.com/sardeeena/Amberly` (from AI Studio GitHub panel or local clone, as `.git` is unavailable inside this build container).
2. Confirm the new GitHub Actions workflow run passes SDK verification (`platforms/android-36` and `platforms/android-37`), `:app:testDebugUnitTest` (with bounded Maven 429 retry if rate-limited), `:app:lintDebug`, `:app:assembleDebug`, and `:app:compileReleaseKotlin`, and uploads all 3 artifacts.

### C. Auth Deep-Link & Device QA
1. Configure Supabase Auth URL allowlist (`amberly://auth/reset-password`, `amberly://auth/verify`) and production SMTP (SPF/DKIM/DMARC).
2. Test registration, verification, password recovery, invalid-link recovery (`onDeepLinkFailed`), token refresh, and sign-out on a physical Android device.
3. Complete the manual visual/accessibility checklist in `docs/ANIMATION_AND_UX_AUDIT.md` across compact phone (`w360dp`), standard phone (`w411dp`), and tablet (`w840dp+`).
4. Optional maintenance PR: clean up non-blocking deprecation/unused-expression warnings in `AdminRepository.kt`, `AdminViewModel.kt`, `SupabaseAuthRepository.kt`, `Cards.kt`, `HelpSupportScreen.kt`, `NotificationsScreen.kt`, `TasksScreen.kt`, and `WalletScreen.kt`, plus unused drawables flagged by Lint.
