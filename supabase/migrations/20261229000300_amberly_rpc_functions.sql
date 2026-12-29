-- Amberly Atomic Server-Side RPC Functions Migration
-- Version: 20261229000300
-- Rules:
--   * Every balance update is atomic (SELECT ... FOR UPDATE), ledger-backed, and idempotent.
--   * Every admin action verifies backend RBAC permission and writes an immutable audit log.
--   * Real money payouts remain strictly disabled (simulated records only).

-- ---------------------------------------------------------------------------
-- 1. Current Caller RBAC Context
-- ---------------------------------------------------------------------------
create or replace function public.get_my_access_context()
returns jsonb
language plpgsql
stable
security definer
set search_path = public
as $$
declare
    v_uid uuid := auth.uid();
    v_roles jsonb;
    v_perms jsonb;
    v_is_staff boolean;
begin
    if v_uid is null then
        raise exception 'Authentication required';
    end if;

    select coalesce(jsonb_agg(distinct ur.role_code), '[]'::jsonb),
           coalesce(bool_or(r.is_staff), false)
      into v_roles, v_is_staff
      from public.user_roles ur
      join public.roles r on r.code = ur.role_code
     where ur.user_id = v_uid;

    if public.has_role('super_admin') then
        select coalesce(jsonb_agg(code), '[]'::jsonb) into v_perms from public.permissions;
    else
        select coalesce(jsonb_agg(distinct rp.permission_code), '[]'::jsonb)
          into v_perms
          from public.user_roles ur
          join public.role_permissions rp on rp.role_code = ur.role_code
         where ur.user_id = v_uid;
    end if;

    return jsonb_build_object(
        'user_id', v_uid,
        'is_staff', v_is_staff,
        'roles', v_roles,
        'permissions', v_perms
    );
end;
$$;

-- ---------------------------------------------------------------------------
-- 2. User Financial RPCs (Atomic, Ledger-Backed, Idempotent)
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
    v_task public.tasks%rowtype;
    v_wallet public.wallet_accounts%rowtype;
    v_points integer;
    v_cash bigint;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;

    if exists (select 1 from public.wallet_ledger_entries where idempotency_key = p_idempotency_key) then
        return jsonb_build_object('status', 'DUPLICATE_IGNORED', 'message', 'Task reward already credited.');
    end if;

    select * into v_task from public.tasks where id = p_task_id and status = 'PUBLISHED';
    if not found then raise exception 'Task is not available.'; end if;

    select * into v_wallet from public.wallet_accounts where user_id = v_uid for update;
    if not found then
        insert into public.wallet_accounts (user_id) values (v_uid) returning * into v_wallet;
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
    v_reward public.rewards_catalog%rowtype;
    v_wallet public.wallet_accounts%rowtype;
    v_settings public.platform_settings%rowtype;
    v_cash_cents bigint := 0;
    v_redemption_id uuid;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;

    if exists (select 1 from public.reward_redemptions where idempotency_key = p_idempotency_key) then
        return jsonb_build_object('status', 'DUPLICATE_IGNORED', 'message', 'Reward redemption already processed.');
    end if;

    select * into v_reward from public.rewards_catalog where id = p_reward_id for update;
    if not found or not v_reward.is_available then raise exception 'Reward unavailable.'; end if;
    if v_reward.inventory_count is not null and v_reward.inventory_count <= 0 then
        raise exception 'Reward is out of stock.';
    end if;

    select * into v_wallet from public.wallet_accounts where user_id = v_uid for update;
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

    select * into v_profile from public.profiles where id = v_uid;
    if v_profile.account_status <> 'ACTIVE' then
        raise exception 'Withdrawals are paused for this account status.';
    end if;

    if exists (select 1 from public.withdrawal_requests where idempotency_key = p_idempotency_key) then
        return jsonb_build_object('status', 'DUPLICATE_IGNORED', 'message', 'Duplicate withdrawal request blocked.');
    end if;

    select * into v_settings from public.platform_settings where id = 1;
    if p_amount_cents < v_settings.min_withdrawal_cents then
        raise exception 'Amount is below the minimum withdrawal limit.';
    end if;
    if p_amount_cents > v_settings.max_withdrawal_cents then
        raise exception 'Amount exceeds the maximum withdrawal limit.';
    end if;

    if p_method_id = 'pm_bank' and p_amount_cents < v_settings.bank_fee_threshold_cents then
        v_fee_cents := v_settings.bank_under_threshold_fee_cents;
    end if;
    v_total_debit := p_amount_cents + v_fee_cents;

    select * into v_wallet from public.wallet_accounts where user_id = v_uid for update;
    if v_wallet.available_cash_cents < v_total_debit then
        raise exception 'Insufficient available cash balance including fees.';
    end if;

    v_ref := 'AMB-' || lpad(v_wallet.withdrawal_sequence::text, 6, '0');

    insert into public.withdrawal_requests (
        idempotency_key, reference_code, user_id, method_id, method_name,
        amount_cents, fee_cents, total_debit_cents, status, is_simulated
    ) values (
        p_idempotency_key, v_ref, v_uid, p_method_id, p_method_name,
        p_amount_cents, v_fee_cents, v_total_debit, 'PENDING', true
    ) returning id into v_req_id;

    insert into public.wallet_ledger_entries (
        user_id, idempotency_key, entry_type, status, title, subtitle,
        points_delta, amount_cents, fee_cents, reference_code, created_by
    ) values (
        v_uid, p_idempotency_key, 'WITHDRAWAL', 'PENDING',
        p_method_name || ' Withdrawal Request', 'Ref ' || v_ref || ' · Simulated pending',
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

-- ---------------------------------------------------------------------------
-- 3. Admin Management RPCs (Strict Backend RBAC + Audit Logs)
-- ---------------------------------------------------------------------------
create or replace function public.admin_review_withdrawal(
    p_request_id uuid,
    p_approve boolean,
    p_note text default ''
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_req public.withdrawal_requests%rowtype;
    v_wallet public.wallet_accounts%rowtype;
    v_new_status text;
begin
    if not public.has_permission('WITHDRAWALS_REVIEW') then
        raise exception 'Permission denied: WITHDRAWALS_REVIEW required';
    end if;

    select * into v_req from public.withdrawal_requests where id = p_request_id for update;
    if not found then raise exception 'Withdrawal request not found.'; end if;
    if v_req.status <> 'PENDING' then raise exception 'Withdrawal request already reviewed.'; end if;

    select * into v_wallet from public.wallet_accounts where user_id = v_req.user_id for update;

    if p_approve then
        v_new_status := 'APPROVED_SIMULATED';
        update public.wallet_accounts
           set pending_withdrawals_cents = greatest(0, pending_withdrawals_cents - v_req.amount_cents),
               completed_withdrawals_cents = completed_withdrawals_cents + v_req.amount_cents,
               updated_at = now()
         where user_id = v_req.user_id;
    else
        v_new_status := 'REJECTED';
        -- Clean rollback of principal + fee via compensating immutable ledger entry
        insert into public.wallet_ledger_entries (
            user_id, idempotency_key, entry_type, status, title, subtitle,
            points_delta, amount_cents, fee_cents, reference_code, created_by
        ) values (
            v_req.user_id, 'wd_rollback_' || v_req.id::text, 'ADJUSTMENT', 'COMPLETED',
            'Withdrawal Refunded (Simulated)', 'Ref ' || v_req.reference_code || ' · ' || coalesce(nullif(p_note, ''), 'Rejected by staff'),
            0, v_req.total_debit_cents, 0, v_req.reference_code, auth.uid()
        );
        update public.wallet_accounts
           set available_cash_cents = available_cash_cents + v_req.total_debit_cents,
               pending_withdrawals_cents = greatest(0, pending_withdrawals_cents - v_req.amount_cents),
               total_fees_cents = greatest(0, total_fees_cents - v_req.fee_cents),
               failed_withdrawals_cents = failed_withdrawals_cents + v_req.amount_cents,
               updated_at = now()
         where user_id = v_req.user_id;
    end if;

    update public.withdrawal_requests
       set status = v_new_status,
           review_note = p_note,
           reviewed_by = auth.uid(),
           reviewed_at = now()
     where id = p_request_id;

    insert into public.notifications (user_id, category, title, description)
    values (
        v_req.user_id, 'WITHDRAWALS',
        case when p_approve then 'Simulated withdrawal approved' else 'Withdrawal request rejected' end,
        'Ref ' || v_req.reference_code || ' · ' || coalesce(nullif(p_note, ''), v_new_status)
    );

    perform public.write_audit_log(
        'WITHDRAWAL_' || v_new_status, 'withdrawal_request', p_request_id::text,
        jsonb_build_object('reference_code', v_req.reference_code, 'amount_cents', v_req.amount_cents, 'note', p_note, 'simulated', true)
    );

    return jsonb_build_object('status', v_new_status, 'simulated', true);
end;
$$;

create or replace function public.admin_adjust_wallet_ledger(
    p_user_id uuid,
    p_points_delta bigint,
    p_cash_delta_cents bigint,
    p_reason text,
    p_idempotency_key text
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_wallet public.wallet_accounts%rowtype;
begin
    if not public.has_permission('WALLET_VIEW') or not public.has_permission('WITHDRAWALS_REVIEW') then
        raise exception 'Permission denied: finance permissions required';
    end if;
    if coalesce(trim(p_reason), '') = '' then
        raise exception 'Adjustment reason is required.';
    end if;
    if exists (select 1 from public.wallet_ledger_entries where idempotency_key = p_idempotency_key) then
        return jsonb_build_object('status', 'DUPLICATE_IGNORED');
    end if;

    select * into v_wallet from public.wallet_accounts where user_id = p_user_id for update;
    if not found then raise exception 'Wallet not found.'; end if;
    if (v_wallet.available_points + p_points_delta) < 0 or (v_wallet.available_cash_cents + p_cash_delta_cents) < 0 then
        raise exception 'Adjustment would make balance negative.';
    end if;

    insert into public.wallet_ledger_entries (
        user_id, idempotency_key, entry_type, status, title, subtitle,
        points_delta, amount_cents, created_by
    ) values (
        p_user_id, p_idempotency_key, 'ADJUSTMENT', 'COMPLETED',
        'Staff Ledger Adjustment', p_reason, p_points_delta, p_cash_delta_cents, auth.uid()
    );

    update public.wallet_accounts
       set available_points = available_points + p_points_delta,
           lifetime_points = lifetime_points + greatest(0, p_points_delta),
           available_cash_cents = available_cash_cents + p_cash_delta_cents,
           lifetime_earnings_cents = lifetime_earnings_cents + greatest(0, p_cash_delta_cents),
           updated_at = now()
     where user_id = p_user_id;

    perform public.write_audit_log(
        'WALLET_ADJUSTMENT', 'wallet_account', p_user_id::text,
        jsonb_build_object('points_delta', p_points_delta, 'cash_delta_cents', p_cash_delta_cents, 'reason', p_reason)
    );

    return jsonb_build_object('status', 'SUCCESS');
end;
$$;

create or replace function public.admin_update_user_status(
    p_user_id uuid,
    p_status text,
    p_reason text
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
begin
    if not public.has_permission('USERS_MANAGE') then
        raise exception 'Permission denied: USERS_MANAGE required';
    end if;
    if p_status not in ('ACTIVE', 'RESTRICTED', 'SUSPENDED') then
        raise exception 'Invalid account status.';
    end if;

    update public.profiles
       set account_status = p_status, status_reason = p_reason
     where id = p_user_id;

    perform public.write_audit_log(
        'USER_STATUS_UPDATED', 'profile', p_user_id::text,
        jsonb_build_object('status', p_status, 'reason', p_reason)
    );
    return jsonb_build_object('status', p_status);
end;
$$;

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
begin
    if not public.has_permission('STAFF_MANAGE') then
        raise exception 'Permission denied: STAFF_MANAGE required';
    end if;
    if not p_grant and p_user_id = auth.uid() and p_role_code = 'super_admin' then
        raise exception 'Cannot revoke your own super_admin role.';
    end if;

    if p_grant then
        insert into public.user_roles (user_id, role_code, assigned_by)
        values (p_user_id, p_role_code, auth.uid())
        on conflict (user_id, role_code) do nothing;
    else
        delete from public.user_roles where user_id = p_user_id and role_code = p_role_code;
    end if;

    perform public.write_audit_log(
        case when p_grant then 'STAFF_ROLE_GRANTED' else 'STAFF_ROLE_REVOKED' end,
        'user_role', p_user_id::text,
        jsonb_build_object('role_code', p_role_code)
    );
    return jsonb_build_object('status', 'SUCCESS');
end;
$$;

create or replace function public.admin_broadcast_campaign(p_campaign_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_camp public.notification_campaigns%rowtype;
    v_count integer := 0;
begin
    if not public.has_permission('CAMPAIGNS_MANAGE') then
        raise exception 'Permission denied: CAMPAIGNS_MANAGE required';
    end if;

    select * into v_camp from public.notification_campaigns where id = p_campaign_id for update;
    if not found then raise exception 'Campaign not found.'; end if;
    if v_camp.status = 'SENT' then return jsonb_build_object('status', 'ALREADY_SENT', 'delivered_count', 0); end if;

    insert into public.notifications (user_id, campaign_id, category, title, description)
    select p.id, v_camp.id, v_camp.category, v_camp.title, v_camp.body
      from public.profiles p
     where (v_camp.target_audience = 'ALL')
        or (v_camp.target_audience = 'ACTIVE_ONLY' and p.account_status = 'ACTIVE')
        or (v_camp.target_audience = 'SPECIFIC_USER' and p.id = v_camp.target_user_id)
        or (v_camp.target_audience = 'STAFF_ONLY' and exists (
            select 1 from public.user_roles ur join public.roles r on r.code = ur.role_code
             where ur.user_id = p.id and r.is_staff = true
        ));
    get diagnostics v_count = row_count;

    update public.notification_campaigns set status = 'SENT', sent_at = now() where id = p_campaign_id;

    perform public.write_audit_log(
        'CAMPAIGN_SENT', 'notification_campaign', p_campaign_id::text,
        jsonb_build_object('delivered_count', v_count, 'target', v_camp.target_audience)
    );
    return jsonb_build_object('status', 'SENT', 'delivered_count', v_count);
end;
$$;

create or replace function public.admin_get_overview_metrics()
returns jsonb
language plpgsql
stable
security definer
set search_path = public
as $$
begin
    if not public.has_permission('OVERVIEW_VIEW') then
        raise exception 'Permission denied: OVERVIEW_VIEW required';
    end if;

    return jsonb_build_object(
        'total_users', (select count(*) from public.profiles),
        'active_users', (select count(*) from public.profiles where account_status = 'ACTIVE'),
        'published_tasks', (select count(*) from public.tasks where status = 'PUBLISHED'),
        'pending_submissions', (select count(*) from public.task_submissions where status = 'UNDER_REVIEW'),
        'pending_withdrawals', (select count(*) from public.withdrawal_requests where status = 'PENDING'),
        'pending_withdrawal_cents', (select coalesce(sum(amount_cents), 0) from public.withdrawal_requests where status = 'PENDING'),
        'open_tickets', (select count(*) from public.support_tickets where status in ('OPEN', 'IN_PROGRESS')),
        'open_fraud_reports', (select count(*) from public.fraud_reports where status in ('OPEN', 'INVESTIGATING')),
        'total_points_outstanding', (select coalesce(sum(available_points), 0) from public.wallet_accounts),
        'total_cash_outstanding_cents', (select coalesce(sum(available_cash_cents), 0) from public.wallet_accounts),
        'total_redemptions', (select count(*) from public.reward_redemptions),
        'total_ledger_entries', (select count(*) from public.wallet_ledger_entries)
    );
end;
$$;
