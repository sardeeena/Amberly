# Final Repository Audit — Amberly Android

**Audit Scope:** Full workspace code, CI workflow, Robolectric 4.16.1 bytecode, Supabase migrations (`000100`–`000800`), Edge Functions, Android client, tests, lint, and security scan.

## 1. Git & CI Environment Facts
- `.git` is **not** present in this workspace and `gh` CLI is unavailable (`NO_GH`), so remote commits, pushes, and GitHub Actions run logs cannot be fetched directly from shell here.
- **Root Cause of CI Failure (`UnsupportedOperationException` at `DefaultSdkProvider.java:170`):**
  - Inspected `org.robolectric.plugins.DefaultSdkProvider` bytecode inside cached `robolectric-4.16.1.jar`.
  - API 34/35 require Java 17; **API 36 requires Java 21** (`bipush 36 ... bipush 21`).
  - `app/src/test/resources/robolectric.properties` pins `sdk=36` (and Robolectric test classes declare `@Config(sdk = [36])`), while `.github/workflows/android-ci.yml` previously installed **JDK 17**.
  - **Fix:** Updated `.github/workflows/android-ci.yml` to **JDK 21 (Temurin)**, added `java -version && javac -version` logging, and added JUnit XML artifact upload. Zero tests were removed, skipped, or weakened.

## 2. Critical Security & Integrity Bugs Caught & Fixed
1. **Account-Deletion Deadlock in PostgreSQL (`20261230000800`):** `wallet_ledger_entries.user_id` had `ON DELETE CASCADE` while `trg_ledger_immutable` blocked `DELETE`/`UPDATE`, and `audit_logs.actor_id` had `ON DELETE SET NULL` while `trg_audit_immutable` blocked `UPDATE`. Migration `20261230000800` switches financial FKs to `ON DELETE SET NULL` and replaces those two triggers with narrowly scoped anonymization-only guards (`prevent_ledger_mutation`, `prevent_audit_mutation`) that preserve 100% immutable financial/audit records while letting `auth.admin.deleteUser(uid)` succeed cleanly.
2. **Unchecked Archival & Missing Storage/Token Cleanup (`delete-account/index.ts`):** Previously ignored `{ error }` on archive reads/upserts and did not remove private attachments or delete push token rows. Hardened every single query/mutation/storage step to fail fast before `auth.admin.deleteUser(uid)`.
3. **Shared-Device FCM Token RLS Conflict (`20261230000800` + `AmberlyRemoteDataSource.kt`):** Added `public.register_device_token(...)` `SECURITY DEFINER` RPC so a second user signing in on the same device can safely reassign the unique FCM token.
4. **Withdrawal Idempotency Ownership & Lock Ordering (`20261230000800`):** `request_withdrawal_atomic` now locks `wallet_accounts` `FOR UPDATE` first, enforces 4–128 char keys, and raises a conflict error instead of leaking another user's `DUPLICATE_IGNORED`.
5. **Release BuildConfig Guard (`app/build.gradle.kts`):** Added `validateReleaseSupabaseConfig` attached to `assembleRelease` and `bundleRelease` to block placeholder, non-HTTPS, or secret/service-role values with redacted error messages.
6. **Edge Function Hardening:** `AmberlyRemoteDataSource.callEdgeFunction` now verifies `SupabaseConfig.isConfigured`; `send-push-notification/index.ts` validates category/route/length allowlists and tracks `notification_deliveries` insert errors.
7. **Warm-Start Push Deep Links (`MainActivity.kt`):** `pendingNotificationRoute` is now updated in `onNewIntent` and cleared once consumed.

## 3. Verified Results
- `bash scripts/check_no_demo_data.sh`: **PASS**
- Secret scan (`app/src/`, `supabase/`, `.github/`, `docs/`): **PASS**
- `:app:testDebugUnitTest`: **89 tests, 0 failures, 0 errors, 0 skipped** (15 test suites)
- `:app:lintDebug`: **0 errors, 68 warnings**
- `:app:assembleDebug`: **BUILD SUCCESSFUL** (`app/build/outputs/apk/debug/app-debug.apk`, 30M)
- `:app:compileReleaseKotlin`: **BUILD SUCCESSFUL**
- `:app:validateReleaseSupabaseConfig`: **Verified fail-fast behavior on placeholder BuildConfig values**
