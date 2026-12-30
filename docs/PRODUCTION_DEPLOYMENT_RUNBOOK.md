# Amberly Production Deployment Runbook

**Rule:** Never apply migrations or enable payout flags directly in production without passing staging verification and explicit sign-off.

## 1. Staging Provisioning
1. Create a dedicated **Supabase Staging** project and link the CLI (`supabase link --project-ref <staging-ref>`).
2. Apply migrations in sequential order (`000100` through `000600`):
   ```bash
   supabase db push
   ```
3. Verify RLS is enabled on every `public` table and confirm `payout_webhook_events` is readable only by staff with `WALLET_VIEW`.
4. Confirm `platform_settings.real_payments_enabled` is `false` and the `CHECK` constraint prevents enabling it.
5. Configure Auth settings:
   - Email confirmations enabled.
   - Custom SMTP configured (see `EXTERNAL_SERVICES_AND_CREDENTIALS.md`).
   - Deep-link redirect URLs registered for password recovery & verification.
   - Enforce MFA for `super_admin` and `finance_manager` staff accounts.
6. Deploy Edge Functions:
   ```bash
   supabase functions deploy admin-payout-simulator
   supabase functions deploy payout-webhook --no-verify-jwt
   ```
   Verify `payout-webhook` returns HTTP `503` while `REAL_PAYMENTS_ENABLED` is unset/`false`.
7. Bootstrap the first `super_admin` account via SQL Editor (one-time manual step using service role; never via client app):
   ```sql
   insert into public.user_roles (user_id, role_code)
   values ('<auth-user-uuid>', 'super_admin')
   on conflict do nothing;
   ```

## 2. Staging Verification Checklist
- [ ] Sign up, verify email, sign in, password reset, and sign out (verify Room cache clears between accounts).
- [ ] Publish at least one task, one survey with questions, and one reward via the Admin Console.
- [ ] Complete a task once, retry with a different idempotency key → confirm `DUPLICATE_IGNORED`.
- [ ] Submit a survey → confirm draft cleared, `survey_responses` persisted, admin approval credits wallet and sends notification.
- [ ] Redeem a reward → confirm atomic point deduction and ledger row.
- [ ] Request a withdrawal → confirm fee/limit rules come from `platform_settings` and `provider_status = 'PENDING_PROVIDER_ACTIVATION'`.
- [ ] Confirm regular users receive permission denied on all admin RPCs and cannot tamper with `notifications` columns other than `is_unread`.
- [ ] Confirm non-`super_admin` cannot grant/revoke `super_admin`.
- [ ] Verify Realtime updates propagate on `wallet_accounts`, `notifications`, `withdrawal_requests`, and `support_messages`.
- [ ] Verify Edit Full Name, Support Ticket create/reply, and Account Deletion request end-to-end.

## 3. Android Release Build & Distribution
1. Supply `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` (`sb_publishable_...`) via CI secrets or AI Studio Secrets panel (never hardcode keys, never embed `sb_secret_...`).
2. Configure production release signing keystore via secure CI secrets (do not commit keystores).
3. Run `./gradlew :app:testDebugUnitTest :app:lintDebug :app:bundleRelease --console=plain`.
4. Upload the signed AAB to Google Play **Internal Testing** track before staged production rollout.

## 4. Rollback Plan
- **Database (`20261229000600`):** As documented in the migration header, drop `payout_webhook_events`, `trg_notifications_protect_cols`, `trg_audit_*`, and the new RPCs, then restore prior RPC definitions from migrations `000200`–`000400` in staging first.
- **Android Client:** Halt Play rollout, publish hotfix or roll back users to the previous track version.
- **Edge Functions:** Redeploy previous function revision or set `MAINTENANCE_MODE = true` in `platform_settings`.
- **Emergency Pause:** Flip `maintenance_mode = true` in Admin Console → Platform Settings to block new withdrawal submissions immediately.

## 5. Enabling Real External Payouts (Future Phase — Currently `BLOCKED`)
Do **not** enable real payouts until ALL items below are completed:
1. Select and contract a licensed payout provider matching target jurisdictions.
2. Complete KYC/AML, tax reporting, terms of service, and legal counsel sign-off.
3. Implement provider adapter behind the `withdrawal_requests` boundary (`provider_code`, `provider_reference`, `provider_status`, `retry_count`).
4. Provision `PAYOUT_WEBHOOK_SIGNING_SECRET`, `PAYOUT_PROVIDER_CODE`, and `PAYOUT_PROVIDER_API_KEY` in Supabase Edge Function secrets.
5. Pass sandbox end-to-end tests covering idempotent payouts, retries, failures/refunds, duplicate webhooks, and reconciliation exports.
6. Remove the `real_payments_enabled = false` lock in a dedicated reviewed migration with finance sign-off.
