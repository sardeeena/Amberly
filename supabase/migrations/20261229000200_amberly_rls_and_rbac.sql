-- Amberly Row Level Security & RBAC Policies Migration
-- Version: 20261229000200
-- Rules:
--   * Zero-trust by default: RLS enabled on every table.
--   * Regular users can NEVER grant themselves staff roles, change account_status, or mutate ledger balances.
--   * All admin permissions are verified on the backend via SECURITY DEFINER helpers.

-- ---------------------------------------------------------------------------
-- 1. Security Helper Functions
-- ---------------------------------------------------------------------------
create or replace function public.has_role(p_role_code text)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1
        from public.user_roles ur
        where ur.user_id = auth.uid()
          and ur.role_code = p_role_code
    );
$$;

create or replace function public.is_staff()
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1
        from public.user_roles ur
        join public.roles r on r.code = ur.role_code
        where ur.user_id = auth.uid()
          and r.is_staff = true
    );
$$;

create or replace function public.has_permission(p_permission_code text)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1
        from public.user_roles ur
        join public.role_permissions rp on rp.role_code = ur.role_code
        where ur.user_id = auth.uid()
          and (ur.role_code = 'super_admin' or rp.permission_code = p_permission_code)
    );
$$;

create or replace function public.write_audit_log(
    p_action text,
    p_target_type text,
    p_target_id text,
    p_details jsonb default '{}'::jsonb
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_email text;
begin
    select email into v_email from public.profiles where id = auth.uid();
    insert into public.audit_logs (actor_id, actor_email, action, target_type, target_id, details)
    values (auth.uid(), v_email, p_action, p_target_type, p_target_id, coalesce(p_details, '{}'::jsonb));
end;
$$;

-- Prevent regular users from escalating their own profile status or counters
create or replace function public.protect_profile_privileged_columns()
returns trigger
language plpgsql
as $$
begin
    if current_setting('role', true) = 'authenticated' and not public.has_permission('USERS_MANAGE') then
        if new.account_status is distinct from old.account_status
           or new.status_reason is distinct from old.status_reason
           or new.membership_level is distinct from old.membership_level
           or new.completed_tasks_count is distinct from old.completed_tasks_count
           or new.completed_surveys_count is distinct from old.completed_surveys_count
           or new.streak_days is distinct from old.streak_days
           or new.email is distinct from old.email then
            raise exception 'Insufficient permission to modify protected profile fields.';
        end if;
    end if;
    return new;
end;
$$;

drop trigger if exists trg_protect_profile_cols on public.profiles;
create trigger trg_protect_profile_cols
    before update on public.profiles
    for each row execute function public.protect_profile_privileged_columns();

-- ---------------------------------------------------------------------------
-- 2. Enable RLS on All Tables
-- ---------------------------------------------------------------------------
alter table public.roles enable row level security;
alter table public.permissions enable row level security;
alter table public.role_permissions enable row level security;
alter table public.profiles enable row level security;
alter table public.user_roles enable row level security;
alter table public.wallet_accounts enable row level security;
alter table public.wallet_ledger_entries enable row level security;
alter table public.tasks enable row level security;
alter table public.task_submissions enable row level security;
alter table public.surveys enable row level security;
alter table public.survey_questions enable row level security;
alter table public.survey_responses enable row level security;
alter table public.rewards_catalog enable row level security;
alter table public.reward_redemptions enable row level security;
alter table public.withdrawal_requests enable row level security;
alter table public.notification_campaigns enable row level security;
alter table public.notifications enable row level security;
alter table public.support_tickets enable row level security;
alter table public.support_messages enable row level security;
alter table public.fraud_reports enable row level security;
alter table public.platform_settings enable row level security;
alter table public.audit_logs enable row level security;

-- ---------------------------------------------------------------------------
-- 3. RLS Policies
-- ---------------------------------------------------------------------------
-- RBAC metadata (read for authenticated, manage for super_admin via STAFF_MANAGE)
create policy roles_select_staff on public.roles for select to authenticated using (public.is_staff());
create policy permissions_select_staff on public.permissions for select to authenticated using (public.is_staff());
create policy role_permissions_select_staff on public.role_permissions for select to authenticated using (public.is_staff());

-- User roles: user can see ONLY their own roles; STAFF_MANAGE sees all; writes go through RPC only
create policy user_roles_select_own_or_staff on public.user_roles for select to authenticated
    using (user_id = auth.uid() or public.has_permission('STAFF_MANAGE'));

-- Profiles
create policy profiles_select_own_or_staff on public.profiles for select to authenticated
    using (id = auth.uid() or public.has_permission('USERS_VIEW'));
create policy profiles_update_own_safe on public.profiles for update to authenticated
    using (id = auth.uid()) with check (id = auth.uid());

-- Wallet accounts & ledger (READ ONLY from client; ALL mutations strictly via SECURITY DEFINER RPC!)
create policy wallet_select_own_or_finance on public.wallet_accounts for select to authenticated
    using (user_id = auth.uid() or public.has_permission('WALLET_VIEW'));
create policy ledger_select_own_or_finance on public.wallet_ledger_entries for select to authenticated
    using (user_id = auth.uid() or public.has_permission('WALLET_VIEW'));

-- Tasks & submissions
create policy tasks_select_published_or_staff on public.tasks for select to authenticated
    using (status = 'PUBLISHED' or public.has_permission('TASKS_VIEW'));
create policy tasks_manage_content on public.tasks for all to authenticated
    using (public.has_permission('TASKS_MANAGE')) with check (public.has_permission('TASKS_MANAGE'));

create policy task_submissions_select on public.task_submissions for select to authenticated
    using (user_id = auth.uid() or public.has_permission('TASKS_VIEW'));
create policy task_submissions_insert_own on public.task_submissions for insert to authenticated
    with check (user_id = auth.uid() and reward_credited = false and status = 'IN_PROGRESS');
create policy task_submissions_update_own_progress on public.task_submissions for update to authenticated
    using (user_id = auth.uid() and reward_credited = false)
    with check (user_id = auth.uid() and reward_credited = false and status in ('IN_PROGRESS', 'UNDER_REVIEW'));

-- Surveys, questions & responses
create policy surveys_select_published_or_staff on public.surveys for select to authenticated
    using (status = 'PUBLISHED' or public.has_permission('SURVEYS_VIEW'));
create policy surveys_manage_content on public.surveys for all to authenticated
    using (public.has_permission('SURVEYS_MANAGE')) with check (public.has_permission('SURVEYS_MANAGE'));

create policy survey_questions_select on public.survey_questions for select to authenticated
    using (
        exists (select 1 from public.surveys s where s.id = survey_id and (s.status = 'PUBLISHED' or public.has_permission('SURVEYS_VIEW')))
    );
create policy survey_questions_manage on public.survey_questions for all to authenticated
    using (public.has_permission('SURVEYS_MANAGE')) with check (public.has_permission('SURVEYS_MANAGE'));

create policy survey_responses_select on public.survey_responses for select to authenticated
    using (user_id = auth.uid() or public.has_permission('SURVEYS_VIEW'));

-- Rewards catalog & redemptions
create policy rewards_select_all_or_staff on public.rewards_catalog for select to authenticated
    using (is_available = true or public.has_permission('REWARDS_VIEW'));
create policy rewards_manage_staff on public.rewards_catalog for all to authenticated
    using (public.has_permission('REWARDS_MANAGE')) with check (public.has_permission('REWARDS_MANAGE'));

create policy redemptions_select_own_or_staff on public.reward_redemptions for select to authenticated
    using (user_id = auth.uid() or public.has_permission('REWARDS_VIEW'));

-- Withdrawals (INSERT/UPDATE only via SECURITY DEFINER RPC!)
create policy withdrawals_select_own_or_finance on public.withdrawal_requests for select to authenticated
    using (user_id = auth.uid() or public.has_permission('WALLET_VIEW'));

-- Notifications & campaigns
create policy notifications_select_own on public.notifications for select to authenticated
    using (user_id = auth.uid() or public.has_permission('CAMPAIGNS_MANAGE'));
create policy notifications_update_own_read on public.notifications for update to authenticated
    using (user_id = auth.uid()) with check (user_id = auth.uid());

create policy campaigns_manage on public.notification_campaigns for all to authenticated
    using (public.has_permission('CAMPAIGNS_MANAGE')) with check (public.has_permission('CAMPAIGNS_MANAGE'));

-- Support tickets & messages
create policy support_tickets_select on public.support_tickets for select to authenticated
    using (user_id = auth.uid() or public.has_permission('SUPPORT_VIEW'));
create policy support_tickets_insert_own on public.support_tickets for insert to authenticated
    with check (user_id = auth.uid() and status = 'OPEN');
create policy support_tickets_update_staff on public.support_tickets for update to authenticated
    using (public.has_permission('SUPPORT_MANAGE')) with check (public.has_permission('SUPPORT_MANAGE'));

create policy support_messages_select on public.support_messages for select to authenticated
    using (
        exists (
            select 1 from public.support_tickets t
            where t.id = ticket_id and (t.user_id = auth.uid() or public.has_permission('SUPPORT_VIEW'))
        )
    );
create policy support_messages_insert on public.support_messages for insert to authenticated
    with check (
        sender_id = auth.uid() and (
            (is_staff_reply = false and exists (select 1 from public.support_tickets t where t.id = ticket_id and t.user_id = auth.uid()))
            or (is_staff_reply = true and public.has_permission('SUPPORT_MANAGE'))
        )
    );

-- Fraud reports
create policy fraud_reports_select_staff on public.fraud_reports for select to authenticated
    using (public.has_permission('FRAUD_VIEW'));
create policy fraud_reports_manage_staff on public.fraud_reports for all to authenticated
    using (public.has_permission('FRAUD_MANAGE')) with check (public.has_permission('FRAUD_MANAGE'));

-- Platform settings
create policy platform_settings_select_auth on public.platform_settings for select to authenticated using (true);
create policy platform_settings_update_staff on public.platform_settings for update to authenticated
    using (public.has_permission('SETTINGS_MANAGE')) with check (public.has_permission('SETTINGS_MANAGE'));

-- Audit logs (READ only for AUDIT_VIEW; written strictly by server functions!)
create policy audit_logs_select_staff on public.audit_logs for select to authenticated
    using (public.has_permission('AUDIT_VIEW'));

-- ---------------------------------------------------------------------------
-- 4. Storage Policies
-- ---------------------------------------------------------------------------
create policy public_assets_read on storage.objects for select
    using (bucket_id = 'amberly-public-assets');
create policy public_assets_manage on storage.objects for all to authenticated
    using (bucket_id = 'amberly-public-assets' and public.has_permission('TASKS_MANAGE'))
    with check (bucket_id = 'amberly-public-assets' and public.has_permission('TASKS_MANAGE'));

create policy private_attachments_owner_insert on storage.objects for insert to authenticated
    with check (
        bucket_id = 'amberly-private-attachments'
        and (storage.foldername(name))[1] = auth.uid()::text
    );
create policy private_attachments_owner_or_staff_read on storage.objects for select to authenticated
    using (
        bucket_id = 'amberly-private-attachments'
        and (
            (storage.foldername(name))[1] = auth.uid()::text
            or public.has_permission('SUPPORT_VIEW')
            or public.has_permission('TASKS_VIEW')
        )
    );
