-- Amberly Production Hardening Migration
-- Version: 20261229000600
-- Rules:
--   * Sequential migration (does NOT edit historical migrations 000100-000500).
--   * Closes privilege-escalation, double-credit, column-tampering, and EXECUTE-grant gaps.
--   * Adds provider-independent payout boundary columns & webhook event ledger.
--   * Keeps REAL PAYMENTS / EXTERNAL PAYOUTS HARD-LOCKED OFF until provider approval.
--   * Adds automatic immutable audit logging for admin mutations and new user/admin RPCs.
--   * Do NOT apply directly to production; verify on staging first.
--
-- Rollback guide (manual, staging only):
--   * Drop new triggers/tables (payout_webhook_events, trg_notifications_protect_cols, trg_audit_*)
--   * Drop new RPCs (update_my_profile, request_account_deletion, reply_support_ticket_user,
--     admin_reply_support_ticket, admin_update_ticket_status, admin_update_fraud_report,
--     admin_update_platform_settings)
--   * Restore previous function bodies from migrations 000200-000400.

-- ---------------------------------------------------------------------------
-- 1. Lock Down SECURITY DEFINER Function EXECUTE Privileges
-- ---------------------------------------------------------------------------
-- Prevent anon / PUBLIC from invoking internal or privileged helpers directly.
revoke all on function public.has_role(text) from public, anon;
grant execute on function public.has_role(text) to authenticated;

revoke all on function public.is_staff() from public, anon;
grant execute on function public.is_staff() to authenticated;

revoke all on function public.has_permission(text) from public, anon;
grant execute on function public.has_permission(text) to authenticated;

-- CRITICAL: Regular users and staff must NEVER forge audit log entries directly.
revoke all on function public.write_audit_log(text, text, text, jsonb) from public, anon, authenticated;

revoke all on function public.get_my_access_context() from public, anon;
grant execute on function public.get_my_access_context() to authenticated;

revoke all on function public.complete_task_atomic(text, text) from public, anon;
grant execute on function public.complete_task_atomic(text, text) to authenticated;

revoke all on function public.redeem_reward_atomic(text, text) from public, anon;
grant execute on function public.redeem_reward_atomic(text, text) to authenticated;

revoke all on function public.request_withdrawal_atomic(text, text, bigint, text) from public, anon;
grant execute on function public.request_withdrawal_atomic(text, text, bigint, text) to authenticated;

revoke all on function public.submit_survey_atomic(text, jsonb, text) from public, anon;
grant execute on function public.submit_survey_atomic(text, jsonb, text) to authenticated;

revoke all on function public.admin_review_withdrawal(uuid, boolean, text) from public, anon;
grant execute on function public.admin_review_withdrawal(uuid, boolean, text) to authenticated;

revoke all on function public.admin_adjust_wallet_ledger(uuid, bigint, bigint, text, text) from public, anon;
grant execute on function public.admin_adjust_wallet_ledger(uuid, bigint, bigint, text, text) to authenticated;

revoke all on function public.admin_update_user_status(uuid, text, text) from public, anon;
grant execute on function public.admin_update_user_status(uuid, text, text) to authenticated;

revoke all on function public.admin_assign_staff_role(uuid, text, boolean) from public, anon;
grant execute on function public.admin_assign_staff_role(uuid, text, boolean) to authenticated;

revoke all on function public.admin_broadcast_campaign(uuid) from public, anon;
grant execute on function public.admin_broadcast_campaign(uuid) to authenticated;

revoke all on function public.admin_get_overview_metrics() from public, anon;
grant execute on function public.admin_get_overview_metrics() to authenticated;

revoke all on function public.admin_review_task_submission(uuid, boolean, text) from public, anon;
grant execute on function public.admin_review_task_submission(uuid, boolean, text) to authenticated;

revoke all on function public.admin_review_survey_response(uuid, boolean, text) from public, anon;
grant execute on function public.admin_review_survey_response(uuid, boolean, text) to authenticated;

revoke all on function public.admin_get_analytics_series(integer) from public, anon;
grant execute on function public.admin_get_analytics_series(integer) to authenticated;

-- ---------------------------------------------------------------------------
-- 2. Protect Notification Columns From Non-Staff Tampering
-- ---------------------------------------------------------------------------
create or replace function public.protect_notification_columns()
returns trigger
language plpgsql
as $$
begin
    if current_setting('role', true) = 'authenticated' and not public.has_permission('CAMPAIGNS_MANAGE') then
        if new.user_id is distinct from old.user_id
           or new.campaign_id is distinct from old.campaign_id
           or new.category is distinct from old.category
           or new.title is distinct from old.title
           or new.description is distinct from old.description
           or new.created_at is distinct from old.created_at then
            raise exception 'Only read state (is_unread) may be updated by notification owners.';
        end if;
    end if;
    return new;
end;
$$;

drop trigger if exists trg_notifications_protect_cols on public.notifications;
create trigger trg_notifications_protect_cols
    before update on public.notifications
    for each row execute function public.protect_notification_columns();

-- ---------------------------------------------------------------------------
-- 3. Automatic Audit Triggers for Staff-Editable Configuration & Catalog Tables
-- ---------------------------------------------------------------------------
create or replace function public.audit_table_mutation()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
    v_action text;
    v_target_id text;
begin
    if current_setting('role', true) <> 'authenticated' then
        return coalesce(new, old);
    end if;
    v_action := upper(tg_table_name) || '_' || upper(tg_op);
    v_target_id := case
        when tg_op = 'DELETE' then (to_jsonb(old) ->> 'id')
        else (to_jsonb(new) ->> 'id')
    end;
    perform public.write_audit_log(
        v_action,
        tg_table_name,
        coalesce(v_target_id, ''),
        jsonb_build_object(
            'op', tg_op,
            'status', coalesce(to_jsonb(new) ->> 'status', to_jsonb(old) ->> 'status')
        )
    );
    return coalesce(new, old);
end;
$$;

drop trigger if exists trg_audit_tasks on public.tasks;
create trigger trg_audit_tasks
    after insert or update or delete on public.tasks
    for each row execute function public.audit_table_mutation();

drop trigger if exists trg_audit_surveys on public.surveys;
create trigger trg_audit_surveys
    after insert or update or delete on public.surveys
    for each row execute function public.audit_table_mutation();

drop trigger if exists trg_audit_rewards on public.rewards_catalog;
create trigger trg_audit_rewards
    after insert or update or delete on public.rewards_catalog
    for each row execute function public.audit_table_mutation();

drop trigger if exists trg_audit_fraud_reports on public.fraud_reports;
create trigger trg_audit_fraud_reports
    after insert or update or delete on public.fraud_reports
    for each row execute function public.audit_table_mutation();

drop trigger if exists trg_audit_platform_settings on public.platform_settings;
create trigger trg_audit_platform_settings
    after update on public.platform_settings
    for each row execute function public.audit_table_mutation();

-- ---------------------------------------------------------------------------
-- 4. Fix admin_assign_staff_role Privilege Escalation
-- ---------------------------------------------------------------------------
create or replace function public.admin_assign_staff_role(
    p_user_id uuid,
    p_role_code text,
    p_grant boolean
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_role text := lower(trim(coalesce(p_role_code, '')));
begin
    if not public.has_permission('STAFF_MANAGE') then
        raise exception 'Permission denied: STAFF_MANAGE required';
    end if;
    if not exists (select 1 from public.roles where code = v_role) then
        raise exception 'Unknown role code: %', v_role;
    end if;
    if v_role = 'super_admin' and not public.has_role('super_admin') then
        raise exception 'Only a Super Admin can grant or revoke the super_admin role.';
    end if;
    if not p_grant and p_user_id = auth.uid() and v_role = 'super_admin' then
        raise exception 'Cannot revoke your own super_admin role.';
    end if;
    if not exists (select 1 from public.profiles where id = p_user_id) then
        raise exception 'Target user profile not found.';
    end if;

    if p_grant then
        insert into public.user_roles (user_id, role_code, assigned_by)
        values (p_user_id, v_role, auth.uid())
        on conflict (user_id, role_code) do nothing;
    else
        delete from public.user_roles where user_id = p_user_id and role_code = v_role;
    end if;

    perform public.write_audit_log(
        case when p_grant then 'STAFF_ROLE_GRANTED' else 'STAFF_ROLE_REVOKED' end,
        'user_role', p_user_id::text,
        jsonb_build_object('role_code', v_role, 'granted', p_grant)
    );
    return jsonb_build_object('status', 'SUCCESS', 'role_code', v_role, 'granted', p_grant);
end;
$$;

-- ---------------------------------------------------------------------------
-- 5. Harden Financial & Task/Survey RPCs Against Abuse & Double-Crediting
-- ---------------------------------------------------------------------------
create or replace function public.complete_task_atomic(
    p_task_id text,
    p_idempotency_key text
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_uid uuid := auth.uid();
    v_profile public.profiles%rowtype;
    v_task public.tasks%rowtype;
    v_wallet public.wallet_accounts%rowtype;
    v_existing_sub public.task_submissions%rowtype;
    v_points integer;
    v_cash bigint;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    if coalesce(trim(p_idempotency_key), '') = '' then
        raise exception 'Idempotency key is required.';
    end if;

    select * into v_profile from public.profiles where id = v_uid;
    if not found or v_profile.account_status <> 'ACTIVE' then
        raise exception 'Task rewards are paused for this account status.';
    end if;

    if exists (select 1 from public.wallet_ledger_entries where idempotency_key = p_idempotency_key) then
        return jsonb_build_object('status', 'DUPLICATE_IGNORED', 'message', 'Task reward already credited.');
    end if;

    select * into v_task from public.tasks where id = p_task_id and status = 'PUBLISHED' for update;
    if not found then raise exception 'Task is not available.'; end if;

    -- Prevent double-crediting the same task even if caller generates a new idempotency key.
    select * into v_existing_sub
      from public.task_submissions
     where task_id = p_task_id and user_id = v_uid
     for update;
    if found and v_existing_sub.reward_credited then
        return jsonb_build_object('status', 'DUPLICATE_IGNORED', 'message', 'Task reward already credited for this account.');
    end if;

    if v_task.spots_left is not null and v_task.spots_left <= 0 then
        raise exception 'No spots remaining for this task.';
    end if;

    select * into v_wallet from public.wallet_accounts where user_id = v_uid for update;
    if not found then
        insert into public.wallet_accounts (user_id) values (v_uid) returning * into v_wallet;
    end if;

    if v_task.spots_left is not null then
        update public.tasks set spots_left = spots_left - 1 where id = p_task_id;
    end if;

    v_points := case when v_task.grant_type in ('POINTS_ONLY', 'POINTS_AND_CASH') then v_task.reward_points else 0 end;
    v_cash := case when v_task.grant_type in ('CASH_ONLY', 'POINTS_AND_CASH') then v_task.reward_cash_cents else 0 end;

    insert into public.wallet_ledger_entries (
        user_id, idempotency_key, entry_type, status, title, subtitle, points_delta, amount_cents, created_by
    ) values (
        v_uid, p_idempotency_key,
        case when v_task.category = 'SURVEYS' then 'SURVEY' else 'TASK' end,
        'COMPLETED', v_task.title, v_task.partner_name || ' · ' || v_task.grant_type,
        v_points, v_cash, v_uid
    );

    update public.wallet_accounts
       set available_points = available_points + v_points,
           lifetime_points = lifetime_points + v_points,
           available_cash_cents = available_cash_cents + v_cash,
           lifetime_earnings_cents = lifetime_earnings_cents + v_cash,
           updated_at = now()
     where user_id = v_uid;

    insert into public.task_submissions (task_id, user_id, status, progress_percent, reward_credited)
    values (p_task_id, v_uid, 'COMPLETED', 1.0, true)
    on conflict (task_id, user_id) do update
        set status = 'COMPLETED', progress_percent = 1.0, reward_credited = true, updated_at = now();

    update public.profiles
       set completed_tasks_count = completed_tasks_count + case when v_task.category = 'SURVEYS' then 0 else 1 end,
           completed_surveys_count = completed_surveys_count + case when v_task.category = 'SURVEYS' then 1 else 0 end
     where id = v_uid;

    return jsonb_build_object('status', 'SUCCESS', 'points_awarded', v_points, 'cash_cents_awarded', v_cash);
end;
$$;

create or replace function public.redeem_reward_atomic(
    p_reward_id text,
    p_idempotency_key text
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_uid uuid := auth.uid();
    v_profile public.profiles%rowtype;
    v_reward public.rewards_catalog%rowtype;
    v_wallet public.wallet_accounts%rowtype;
    v_settings public.platform_settings%rowtype;
    v_cash_cents bigint := 0;
    v_redemption_id uuid;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    if coalesce(trim(p_idempotency_key), '') = '' then
        raise exception 'Idempotency key is required.';
    end if;

    select * into v_profile from public.profiles where id = v_uid;
    if not found or v_profile.account_status <> 'ACTIVE' then
        raise exception 'Reward redemptions are paused for this account status.';
    end if;

    if exists (select 1 from public.reward_redemptions where idempotency_key = p_idempotency_key) then
        return jsonb_build_object('status', 'DUPLICATE_IGNORED', 'message', 'Reward redemption already processed.');
    end if;

    select * into v_reward from public.rewards_catalog where id = p_reward_id for update;
    if not found or not v_reward.is_available then raise exception 'Reward unavailable.'; end if;
    if v_reward.inventory_count is not null and v_reward.inventory_count <= 0 then
        raise exception 'Reward is out of stock.';
    end if;

    select * into v_wallet from public.wallet_accounts where user_id = v_uid for update;
    if not found then
        insert into public.wallet_accounts (user_id) values (v_uid) returning * into v_wallet;
    end if;
    if v_wallet.available_points < v_reward.required_points then
        raise exception 'Insufficient points balance.';
    end if;

    select * into v_settings from public.platform_settings where id = 1;
    if v_reward.category = 'CASH' then
        v_cash_cents := (v_reward.required_points::bigint * 100) / coalesce(v_settings.points_per_usd, 100);
    end if;

    if v_reward.inventory_count is not null then
        update public.rewards_catalog set inventory_count = inventory_count - 1 where id = p_reward_id;
    end if;

    insert into public.reward_redemptions (idempotency_key, user_id, reward_id, points_spent, cash_converted_cents, status)
    values (p_idempotency_key, v_uid, p_reward_id, v_reward.required_points, v_cash_cents, 'COMPLETED')
    returning id into v_redemption_id;

    insert into public.wallet_ledger_entries (
        user_id, idempotency_key, entry_type, status, title, subtitle, points_delta, amount_cents, created_by
    ) values (
        v_uid, p_idempotency_key, 'REDEMPTION', 'COMPLETED',
        'Redeemed: ' || v_reward.title, v_reward.provider,
        -v_reward.required_points, v_cash_cents, v_uid
    );

    update public.wallet_accounts
       set available_points = available_points - v_reward.required_points,
           redeemed_points = redeemed_points + v_reward.required_points,
           available_cash_cents = available_cash_cents + v_cash_cents,
           lifetime_earnings_cents = lifetime_earnings_cents + v_cash_cents,
           updated_at = now()
     where user_id = v_uid;

    return jsonb_build_object(
        'status', 'SUCCESS',
        'redemption_id', v_redemption_id,
        'points_spent', v_reward.required_points,
        'cash_converted_cents', v_cash_cents
    );
end;
$$;

create or replace function public.request_withdrawal_atomic(
    p_method_id text,
    p_method_name text,
    p_amount_cents bigint,
    p_idempotency_key text
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_uid uuid := auth.uid();
    v_settings public.platform_settings%rowtype;
    v_wallet public.wallet_accounts%rowtype;
    v_profile public.profiles%rowtype;
    v_fee_cents bigint := 0;
    v_total_debit bigint;
    v_ref text;
    v_req_id uuid;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    if coalesce(trim(p_idempotency_key), '') = '' then
        raise exception 'Idempotency key is required.';
    end if;

    select * into v_profile from public.profiles where id = v_uid;
    if not found or v_profile.account_status <> 'ACTIVE' then
        raise exception 'Withdrawals are paused for this account status.';
    end if;

    if exists (select 1 from public.withdrawal_requests where idempotency_key = p_idempotency_key) then
        return jsonb_build_object('status', 'DUPLICATE_IGNORED', 'message', 'Duplicate withdrawal request blocked.');
    end if;

    select * into v_settings from public.platform_settings where id = 1;
    if p_amount_cents < coalesce(v_settings.min_withdrawal_cents, 500) then
        raise exception 'Amount is below the minimum withdrawal limit.';
    end if;
    if p_amount_cents > coalesce(v_settings.max_withdrawal_cents, 50000) then
        raise exception 'Amount exceeds the maximum withdrawal limit.';
    end if;

    if p_method_id = 'pm_bank' and p_amount_cents < coalesce(v_settings.bank_fee_threshold_cents, 2500) then
        v_fee_cents := coalesce(v_settings.bank_under_threshold_fee_cents, 50);
    end if;
    v_total_debit := p_amount_cents + v_fee_cents;

    select * into v_wallet from public.wallet_accounts where user_id = v_uid for update;
    if not found then
        insert into public.wallet_accounts (user_id) values (v_uid) returning * into v_wallet;
    end if;
    if v_wallet.available_cash_cents < v_total_debit then
        raise exception 'Insufficient available cash balance including fees.';
    end if;

    v_ref := 'AMB-' || lpad(v_wallet.withdrawal_sequence::text, 6, '0');

    insert into public.withdrawal_requests (
        idempotency_key, reference_code, user_id, method_id, method_name,
        amount_cents, fee_cents, total_debit_cents, status, is_simulated, provider_status
    ) values (
        p_idempotency_key, v_ref, v_uid, p_method_id, p_method_name,
        p_amount_cents, v_fee_cents, v_total_debit, 'PENDING', true, 'PENDING_PROVIDER_ACTIVATION'
    ) returning id into v_req_id;

    insert into public.wallet_ledger_entries (
        user_id, idempotency_key, entry_type, status, title, subtitle,
        points_delta, amount_cents, fee_cents, reference_code, created_by
    ) values (
        v_uid, p_idempotency_key, 'WITHDRAWAL', 'PENDING',
        p_method_name || ' Withdrawal Request', 'Ref ' || v_ref || ' · Pending review (payout provider inactive)',
        0, -v_total_debit, v_fee_cents, v_ref, v_uid
    );

    update public.wallet_accounts
       set available_cash_cents = available_cash_cents - v_total_debit,
           pending_withdrawals_cents = pending_withdrawals_cents + p_amount_cents,
           total_fees_cents = total_fees_cents + v_fee_cents,
           withdrawal_sequence = withdrawal_sequence + 1,
           updated_at = now()
     where user_id = v_uid;

    return jsonb_build_object(
        'status', 'SUCCESS',
        'request_id', v_req_id,
        'reference_code', v_ref,
        'amount_cents', p_amount_cents,
        'fee_cents', v_fee_cents
    );
end;
$$;

create or replace function public.submit_survey_atomic(
    p_survey_id text,
    p_answers jsonb,
    p_idempotency_key text
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_uid uuid := auth.uid();
    v_profile public.profiles%rowtype;
    v_survey public.surveys%rowtype;
    v_resp_id uuid;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;

    select * into v_profile from public.profiles where id = v_uid;
    if not found or v_profile.account_status <> 'ACTIVE' then
        raise exception 'Survey submissions are paused for this account status.';
    end if;

    select * into v_survey from public.surveys where id = p_survey_id and status = 'PUBLISHED';
    if not found then raise exception 'Survey is not available.'; end if;

    insert into public.survey_responses (survey_id, user_id, answers, status)
    values (p_survey_id, v_uid, coalesce(p_answers, '{}'::jsonb), 'SUBMITTED')
    on conflict (survey_id, user_id) do nothing
    returning id into v_resp_id;

    if v_resp_id is null then
        return jsonb_build_object('status', 'DUPLICATE_IGNORED', 'message', 'Survey response already submitted.');
    end if;

    return jsonb_build_object('status', 'SUBMITTED', 'response_id', v_resp_id);
end;
$$;

create or replace function public.admin_review_task_submission(
    p_submission_id uuid,
    p_approve boolean,
    p_note text default ''
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_sub public.task_submissions%rowtype;
    v_task public.tasks%rowtype;
    v_wallet public.wallet_accounts%rowtype;
    v_points integer := 0;
    v_cash bigint := 0;
    v_new_status text;
begin
    if not public.has_permission('TASKS_MANAGE') then
        raise exception 'Permission denied: TASKS_MANAGE required';
    end if;

    select * into v_sub from public.task_submissions where id = p_submission_id for update;
    if not found then raise exception 'Submission not found.'; end if;
    if v_sub.reward_credited then
        return jsonb_build_object('status', 'ALREADY_CREDITED');
    end if;

    select * into v_task from public.tasks where id = v_sub.task_id;
    if not found then raise exception 'Associated task not found.'; end if;

    if p_approve then
        v_new_status := 'APPROVED';
        v_points := case when v_task.grant_type in ('POINTS_ONLY', 'POINTS_AND_CASH') then v_task.reward_points else 0 end;
        v_cash := case when v_task.grant_type in ('CASH_ONLY', 'POINTS_AND_CASH') then v_task.reward_cash_cents else 0 end;

        select * into v_wallet from public.wallet_accounts where user_id = v_sub.user_id for update;
        if not found then
            insert into public.wallet_accounts (user_id) values (v_sub.user_id) returning * into v_wallet;
        end if;

        insert into public.wallet_ledger_entries (
            user_id, idempotency_key, entry_type, status, title, subtitle,
            points_delta, amount_cents, created_by
        ) values (
            v_sub.user_id, 'admin_task_' || v_sub.id::text, 'TASK', 'COMPLETED',
            v_task.title, 'Approved by staff', v_points, v_cash, auth.uid()
        );

        update public.wallet_accounts
           set available_points = available_points + v_points,
               lifetime_points = lifetime_points + v_points,
               available_cash_cents = available_cash_cents + v_cash,
               lifetime_earnings_cents = lifetime_earnings_cents + v_cash,
               updated_at = now()
         where user_id = v_sub.user_id;

        update public.profiles
           set completed_tasks_count = completed_tasks_count + 1
         where id = v_sub.user_id;
    else
        v_new_status := 'REJECTED';
    end if;

    update public.task_submissions
       set status = v_new_status,
           reward_credited = p_approve,
           review_note = p_note,
           reviewed_by = auth.uid(),
           reviewed_at = now()
     where id = p_submission_id;

    insert into public.notifications (user_id, category, title, description)
    values (
        v_sub.user_id, 'TASKS',
        case when p_approve then 'Task approved' else 'Task submission declined' end,
        v_task.title || case when coalesce(trim(p_note), '') <> '' then ' · ' || trim(p_note) else '' end
    );

    perform public.write_audit_log(
        'TASK_SUBMISSION_' || v_new_status, 'task_submission', p_submission_id::text,
        jsonb_build_object('task_id', v_sub.task_id, 'points', v_points, 'cash_cents', v_cash, 'note', p_note)
    );
    return jsonb_build_object('status', v_new_status, 'points_awarded', v_points, 'cash_cents_awarded', v_cash);
end;
$$;

create or replace function public.admin_review_survey_response(
    p_response_id uuid,
    p_approve boolean,
    p_note text default ''
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_resp public.survey_responses%rowtype;
    v_survey public.surveys%rowtype;
    v_wallet public.wallet_accounts%rowtype;
    v_new_status text;
begin
    if not public.has_permission('SURVEYS_MANAGE') then
        raise exception 'Permission denied: SURVEYS_MANAGE required';
    end if;

    select * into v_resp from public.survey_responses where id = p_response_id for update;
    if not found then raise exception 'Survey response not found.'; end if;
    if v_resp.reward_credited then
        return jsonb_build_object('status', 'ALREADY_CREDITED');
    end if;

    select * into v_survey from public.surveys where id = v_resp.survey_id;
    if not found then raise exception 'Associated survey not found.'; end if;

    if p_approve then
        v_new_status := 'APPROVED';
        select * into v_wallet from public.wallet_accounts where user_id = v_resp.user_id for update;
        if not found then
            insert into public.wallet_accounts (user_id) values (v_resp.user_id) returning * into v_wallet;
        end if;

        insert into public.wallet_ledger_entries (
            user_id, idempotency_key, entry_type, status, title, subtitle,
            points_delta, amount_cents, created_by
        ) values (
            v_resp.user_id, 'admin_survey_' || v_resp.id::text, 'SURVEY', 'COMPLETED',
            v_survey.title, 'Survey approved by staff', v_survey.reward_points, v_survey.reward_cash_cents, auth.uid()
        );

        update public.wallet_accounts
           set available_points = available_points + v_survey.reward_points,
               lifetime_points = lifetime_points + v_survey.reward_points,
               available_cash_cents = available_cash_cents + v_survey.reward_cash_cents,
               lifetime_earnings_cents = lifetime_earnings_cents + v_survey.reward_cash_cents,
               updated_at = now()
         where user_id = v_resp.user_id;

        update public.profiles
           set completed_surveys_count = completed_surveys_count + 1
         where id = v_resp.user_id;
    else
        v_new_status := 'REJECTED';
    end if;

    update public.survey_responses
       set status = v_new_status,
           reward_credited = p_approve,
           review_note = p_note,
           reviewed_by = auth.uid(),
           reviewed_at = now()
     where id = p_response_id;

    insert into public.notifications (user_id, category, title, description)
    values (
        v_resp.user_id, 'TASKS',
        case when p_approve then 'Survey approved' else 'Survey response declined' end,
        v_survey.title || case when coalesce(trim(p_note), '') <> '' then ' · ' || trim(p_note) else '' end
    );

    perform public.write_audit_log(
        'SURVEY_RESPONSE_' || v_new_status, 'survey_response', p_response_id::text,
        jsonb_build_object('survey_id', v_resp.survey_id, 'note', p_note)
    );
    return jsonb_build_object('status', v_new_status);
end;
$$;

-- ---------------------------------------------------------------------------
-- 6. New User Self-Service & Audited Admin RPCs
-- ---------------------------------------------------------------------------
create or replace function public.update_my_profile(p_full_name text)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_uid uuid := auth.uid();
    v_name text := trim(coalesce(p_full_name, ''));
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    if length(v_name) < 2 or length(v_name) > 80 then
        raise exception 'Full name must be between 2 and 80 characters.';
    end if;

    update public.profiles
       set full_name = v_name,
           updated_at = now()
     where id = v_uid;

    return jsonb_build_object('status', 'UPDATED', 'full_name', v_name);
end;
$$;

revoke all on function public.update_my_profile(text) from public, anon;
grant execute on function public.update_my_profile(text) to authenticated;

-- Account deactivation / deletion request: restricts account immediately while
-- preserving append-only financial ledger & audit logs for legal compliance.
create or replace function public.request_account_deletion(p_reason text default '')
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_uid uuid := auth.uid();
    v_ticket_id uuid;
    v_reason text := left(trim(coalesce(p_reason, 'User requested account deletion')), 1000);
begin
    if v_uid is null then raise exception 'Authentication required'; end if;

    update public.profiles
       set account_status = 'RESTRICTED',
           status_reason = 'Account deletion requested by user',
           updated_at = now()
     where id = v_uid;

    insert into public.support_tickets (user_id, subject, category, priority, status)
    values (v_uid, 'Account Deletion Request', 'ACCOUNT', 'HIGH', 'OPEN')
    returning id into v_ticket_id;

    insert into public.support_messages (ticket_id, sender_id, is_staff_reply, body)
    values (v_ticket_id, v_uid, false, v_reason);

    perform public.write_audit_log(
        'ACCOUNT_DELETION_REQUESTED', 'profile', v_uid::text,
        jsonb_build_object('ticket_id', v_ticket_id, 'reason', v_reason)
    );

    return jsonb_build_object('status', 'REQUESTED', 'ticket_id', v_ticket_id);
end;
$$;

revoke all on function public.request_account_deletion(text) from public, anon;
grant execute on function public.request_account_deletion(text) to authenticated;

create or replace function public.reply_support_ticket_user(
    p_ticket_id uuid,
    p_body text
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_uid uuid := auth.uid();
    v_ticket public.support_tickets%rowtype;
    v_body text := trim(coalesce(p_body, ''));
    v_msg_id uuid;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    if length(v_body) = 0 or length(v_body) > 4000 then
        raise exception 'Message must be between 1 and 4000 characters.';
    end if;

    select * into v_ticket from public.support_tickets where id = p_ticket_id and user_id = v_uid;
    if not found then raise exception 'Support ticket not found.'; end if;
    if v_ticket.status = 'CLOSED' then
        raise exception 'This ticket is closed. Please open a new request.';
    end if;

    insert into public.support_messages (ticket_id, sender_id, is_staff_reply, body)
    values (p_ticket_id, v_uid, false, v_body)
    returning id into v_msg_id;

    update public.support_tickets
       set status = case when status = 'RESOLVED' then 'OPEN' else status end,
           updated_at = now()
     where id = p_ticket_id;

    return jsonb_build_object('status', 'SENT', 'message_id', v_msg_id);
end;
$$;

revoke all on function public.reply_support_ticket_user(uuid, text) from public, anon;
grant execute on function public.reply_support_ticket_user(uuid, text) to authenticated;

create or replace function public.admin_reply_support_ticket(
    p_ticket_id uuid,
    p_body text
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_ticket public.support_tickets%rowtype;
    v_body text := trim(coalesce(p_body, ''));
    v_msg_id uuid;
begin
    if not public.has_permission('SUPPORT_MANAGE') then
        raise exception 'Permission denied: SUPPORT_MANAGE required';
    end if;
    if length(v_body) = 0 or length(v_body) > 4000 then
        raise exception 'Reply must be between 1 and 4000 characters.';
    end if;

    select * into v_ticket from public.support_tickets where id = p_ticket_id for update;
    if not found then raise exception 'Support ticket not found.'; end if;

    insert into public.support_messages (ticket_id, sender_id, is_staff_reply, body)
    values (p_ticket_id, auth.uid(), true, v_body)
    returning id into v_msg_id;

    update public.support_tickets
       set status = case when status = 'OPEN' then 'IN_PROGRESS' else status end,
           assigned_to = coalesce(assigned_to, auth.uid()),
           updated_at = now()
     where id = p_ticket_id;

    insert into public.notifications (user_id, category, title, description)
    values (v_ticket.user_id, 'ACCOUNT', 'Support reply: ' || left(v_ticket.subject, 80), left(v_body, 160));

    perform public.write_audit_log(
        'SUPPORT_TICKET_REPLIED', 'support_ticket', p_ticket_id::text,
        jsonb_build_object('message_id', v_msg_id)
    );

    return jsonb_build_object('status', 'SENT', 'message_id', v_msg_id);
end;
$$;

revoke all on function public.admin_reply_support_ticket(uuid, text) from public, anon;
grant execute on function public.admin_reply_support_ticket(uuid, text) to authenticated;

create or replace function public.admin_update_ticket_status(
    p_ticket_id uuid,
    p_status text
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_ticket public.support_tickets%rowtype;
    v_status text := upper(trim(coalesce(p_status, '')));
begin
    if not public.has_permission('SUPPORT_MANAGE') then
        raise exception 'Permission denied: SUPPORT_MANAGE required';
    end if;
    if v_status not in ('OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED') then
        raise exception 'Invalid ticket status: %', v_status;
    end if;

    select * into v_ticket from public.support_tickets where id = p_ticket_id for update;
    if not found then raise exception 'Support ticket not found.'; end if;

    update public.support_tickets
       set status = v_status,
           assigned_to = coalesce(assigned_to, auth.uid()),
           updated_at = now()
     where id = p_ticket_id;

    perform public.write_audit_log(
        'SUPPORT_TICKET_STATUS_UPDATED', 'support_ticket', p_ticket_id::text,
        jsonb_build_object('status', v_status, 'previous_status', v_ticket.status)
    );

    return jsonb_build_object('status', v_status);
end;
$$;

revoke all on function public.admin_update_ticket_status(uuid, text) from public, anon;
grant execute on function public.admin_update_ticket_status(uuid, text) to authenticated;

create or replace function public.admin_update_fraud_report(
    p_report_id uuid,
    p_status text,
    p_resolution_note text default ''
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_status text := upper(trim(coalesce(p_status, '')));
    v_note text := trim(coalesce(p_resolution_note, ''));
begin
    if not public.has_permission('FRAUD_MANAGE') then
        raise exception 'Permission denied: FRAUD_MANAGE required';
    end if;
    if v_status not in ('OPEN', 'INVESTIGATING', 'RESOLVED', 'DISMISSED') then
        raise exception 'Invalid fraud report status: %', v_status;
    end if;

    update public.fraud_reports
       set status = v_status,
           resolution_note = nullif(v_note, ''),
           assigned_to = coalesce(assigned_to, auth.uid()),
           resolved_by = case when v_status in ('RESOLVED', 'DISMISSED') then auth.uid() else resolved_by end,
           resolved_at = case when v_status in ('RESOLVED', 'DISMISSED') then now() else resolved_at end,
           updated_at = now()
     where id = p_report_id;

    if not found then raise exception 'Fraud report not found.'; end if;

    perform public.write_audit_log(
        'FRAUD_REPORT_UPDATED', 'fraud_report', p_report_id::text,
        jsonb_build_object('status', v_status, 'note', v_note)
    );

    return jsonb_build_object('status', v_status);
end;
$$;

revoke all on function public.admin_update_fraud_report(uuid, text, text) from public, anon;
grant execute on function public.admin_update_fraud_report(uuid, text, text) to authenticated;

create or replace function public.admin_update_platform_settings(
    p_points_per_usd integer,
    p_min_withdrawal_cents bigint,
    p_max_withdrawal_cents bigint,
    p_bank_fee_threshold_cents bigint,
    p_bank_under_threshold_fee_cents bigint,
    p_maintenance_mode boolean
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
begin
    if not public.has_permission('SETTINGS_MANAGE') then
        raise exception 'Permission denied: SETTINGS_MANAGE required';
    end if;
    if p_points_per_usd <= 0 then
        raise exception 'points_per_usd must be positive.';
    end if;
    if p_min_withdrawal_cents < 0 or p_max_withdrawal_cents < p_min_withdrawal_cents then
        raise exception 'Invalid withdrawal limits.';
    end if;
    if p_bank_fee_threshold_cents < 0 or p_bank_under_threshold_fee_cents < 0 then
        raise exception 'Fee thresholds and fees cannot be negative.';
    end if;

    -- real_payments_enabled stays hard-locked to false by table CHECK constraint.
    update public.platform_settings
       set points_per_usd = p_points_per_usd,
           min_withdrawal_cents = p_min_withdrawal_cents,
           max_withdrawal_cents = p_max_withdrawal_cents,
           bank_fee_threshold_cents = p_bank_fee_threshold_cents,
           bank_under_threshold_fee_cents = p_bank_under_threshold_fee_cents,
           maintenance_mode = coalesce(p_maintenance_mode, false),
           real_payments_enabled = false,
           updated_by = auth.uid(),
           updated_at = now()
     where id = 1;

    perform public.write_audit_log(
        'PLATFORM_SETTINGS_UPDATED', 'platform_settings', '1',
        jsonb_build_object(
            'points_per_usd', p_points_per_usd,
            'min_withdrawal_cents', p_min_withdrawal_cents,
            'max_withdrawal_cents', p_max_withdrawal_cents,
            'maintenance_mode', coalesce(p_maintenance_mode, false),
            'real_payments_enabled', false
        )
    );

    return jsonb_build_object('status', 'UPDATED', 'real_payments_enabled', false);
end;
$$;

revoke all on function public.admin_update_platform_settings(integer, bigint, bigint, bigint, bigint, boolean) from public, anon;
grant execute on function public.admin_update_platform_settings(integer, bigint, bigint, bigint, bigint, boolean) to authenticated;

-- ---------------------------------------------------------------------------
-- 7. Provider-Independent Payout Boundary & Webhook Event Ledger
-- ---------------------------------------------------------------------------
-- Prepares the schema for a future approved payout provider WITHOUT enabling real payouts.
alter table public.withdrawal_requests
    add column if not exists provider_code text,
    add column if not exists provider_reference text,
    add column if not exists provider_status text not null default 'PENDING_PROVIDER_ACTIVATION',
    add column if not exists webhook_verified_at timestamptz,
    add column if not exists failure_reason text,
    add column if not exists retry_count integer not null default 0 check (retry_count >= 0);

create table if not exists public.payout_webhook_events (
    id uuid primary key default gen_random_uuid(),
    provider_code text not null,
    event_id text not null unique,
    event_type text not null,
    withdrawal_request_id uuid references public.withdrawal_requests(id) on delete set null,
    signature_verified boolean not null default false,
    payload jsonb not null default '{}'::jsonb,
    processed_at timestamptz,
    processing_status text not null default 'RECEIVED'
        check (processing_status in ('RECEIVED', 'IGNORED_DISABLED', 'PROCESSED', 'FAILED')),
    created_at timestamptz not null default now()
);

alter table public.payout_webhook_events enable row level security;

drop policy if exists payout_webhooks_select_finance on public.payout_webhook_events;
create policy payout_webhooks_select_finance on public.payout_webhook_events
    for select to authenticated
    using (public.has_permission('WALLET_VIEW'));

-- ---------------------------------------------------------------------------
-- 8. Realtime Publication (Guarded for Idempotency)
-- ---------------------------------------------------------------------------
do $$
declare
    t text;
begin
    if exists (select 1 from pg_publication where pubname = 'supabase_realtime') then
        foreach t in array array['wallet_accounts', 'notifications', 'withdrawal_requests', 'support_messages'] loop
            if not exists (
                select 1 from pg_publication_tables
                 where pubname = 'supabase_realtime'
                   and schemaname = 'public'
                   and tablename = t
            ) then
                execute format('alter publication supabase_realtime add table public.%I', t);
            end if;
        end loop;
    end if;
end;
$$;
