-- Amberly Core Schema Migration
-- Version: 20261229000100
-- Rules:
--   * All monetary values are stored as integer minor units (BIGINT cents). Never FLOAT/DOUBLE.
--   * Balances are derived from / reconciled against immutable wallet_ledger_entries.
--   * Real payments, external payouts, and payment gateways remain disabled by default.

create extension if not exists "pgcrypto";

-- ---------------------------------------------------------------------------
-- 1. Roles, Permissions, and RBAC Mapping
-- ---------------------------------------------------------------------------
create table if not exists public.roles (
    code text primary key,
    display_name text not null,
    description text not null,
    is_staff boolean not null default false,
    created_at timestamptz not null default now()
);

create table if not exists public.permissions (
    code text primary key,
    description text not null
);

create table if not exists public.role_permissions (
    role_code text not null references public.roles(code) on delete cascade,
    permission_code text not null references public.permissions(code) on delete cascade,
    primary key (role_code, permission_code)
);

-- ---------------------------------------------------------------------------
-- 2. User Profiles & Role Assignments
-- ---------------------------------------------------------------------------
create table if not exists public.profiles (
    id uuid primary key references auth.users(id) on delete cascade,
    email text not null unique,
    full_name text not null default 'Amberly Member',
    avatar_url text,
    membership_level text not null default 'Amber',
    account_status text not null default 'ACTIVE'
        check (account_status in ('ACTIVE', 'RESTRICTED', 'SUSPENDED')),
    status_reason text,
    completed_tasks_count integer not null default 0 check (completed_tasks_count >= 0),
    completed_surveys_count integer not null default 0 check (completed_surveys_count >= 0),
    streak_days integer not null default 0 check (streak_days >= 0),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create table if not exists public.user_roles (
    user_id uuid not null references public.profiles(id) on delete cascade,
    role_code text not null references public.roles(code) on delete restrict,
    assigned_by uuid references public.profiles(id) on delete set null,
    assigned_at timestamptz not null default now(),
    primary key (user_id, role_code)
);

create index if not exists idx_user_roles_role_code on public.user_roles(role_code);

-- ---------------------------------------------------------------------------
-- 3. Immutable Wallet Ledger & Account Summary
-- ---------------------------------------------------------------------------
create table if not exists public.wallet_accounts (
    user_id uuid primary key references public.profiles(id) on delete cascade,
    available_points bigint not null default 0 check (available_points >= 0),
    lifetime_points bigint not null default 0 check (lifetime_points >= 0),
    pending_points bigint not null default 0 check (pending_points >= 0),
    redeemed_points bigint not null default 0 check (redeemed_points >= 0),
    available_cash_cents bigint not null default 0 check (available_cash_cents >= 0),
    pending_cash_cents bigint not null default 0 check (pending_cash_cents >= 0),
    lifetime_earnings_cents bigint not null default 0 check (lifetime_earnings_cents >= 0),
    total_fees_cents bigint not null default 0 check (total_fees_cents >= 0),
    completed_withdrawals_cents bigint not null default 0 check (completed_withdrawals_cents >= 0),
    pending_withdrawals_cents bigint not null default 0 check (pending_withdrawals_cents >= 0),
    failed_withdrawals_cents bigint not null default 0 check (failed_withdrawals_cents >= 0),
    withdrawal_sequence bigint not null default 1 check (withdrawal_sequence >= 1),
    updated_at timestamptz not null default now()
);

create table if not exists public.wallet_ledger_entries (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.profiles(id) on delete cascade,
    idempotency_key text not null unique,
    entry_type text not null check (entry_type in (
        'TASK', 'SURVEY', 'BONUS', 'REDEMPTION', 'WITHDRAWAL', 'ADJUSTMENT'
    )),
    status text not null check (status in ('COMPLETED', 'PENDING', 'FAILED')),
    title text not null,
    subtitle text not null default '',
    points_delta bigint not null default 0,
    amount_cents bigint not null default 0,
    fee_cents bigint not null default 0 check (fee_cents >= 0),
    reference_code text,
    metadata jsonb not null default '{}'::jsonb,
    created_by uuid references public.profiles(id) on delete set null,
    created_at timestamptz not null default now()
);

create index if not exists idx_ledger_user_created on public.wallet_ledger_entries(user_id, created_at desc);

-- ---------------------------------------------------------------------------
-- 4. Tasks, Offers & Submissions
-- ---------------------------------------------------------------------------
create table if not exists public.tasks (
    id text primary key,
    title text not null,
    subtitle text not null default '',
    description text not null default '',
    category text not null check (category in ('SURVEYS', 'TASKS', 'OFFERS', 'GAMES', 'CHALLENGES')),
    grant_type text not null check (grant_type in ('POINTS_ONLY', 'CASH_ONLY', 'POINTS_AND_CASH')),
    reward_points integer not null default 0 check (reward_points >= 0),
    reward_cash_cents bigint not null default 0 check (reward_cash_cents >= 0),
    estimated_minutes integer not null default 5 check (estimated_minutes > 0),
    difficulty text not null default 'EASY' check (difficulty in ('EASY', 'MEDIUM', 'HARD')),
    status text not null default 'DRAFT' check (status in ('DRAFT', 'PUBLISHED', 'PAUSED', 'ARCHIVED')),
    partner_name text not null default 'Amberly',
    image_path text,
    requirements jsonb not null default '[]'::jsonb,
    instructions jsonb not null default '[]'::jsonb,
    eligibility text not null default 'Open to all verified accounts',
    spots_left integer check (spots_left is null or spots_left >= 0),
    is_featured boolean not null default false,
    is_recommended boolean not null default false,
    created_by uuid references public.profiles(id) on delete set null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create table if not exists public.task_submissions (
    id uuid primary key default gen_random_uuid(),
    task_id text not null references public.tasks(id) on delete cascade,
    user_id uuid not null references public.profiles(id) on delete cascade,
    status text not null default 'IN_PROGRESS'
        check (status in ('IN_PROGRESS', 'UNDER_REVIEW', 'APPROVED', 'REJECTED', 'COMPLETED')),
    progress_percent real not null default 0 check (progress_percent >= 0 and progress_percent <= 1),
    proof_note text,
    proof_storage_path text,
    review_note text,
    reviewed_by uuid references public.profiles(id) on delete set null,
    reviewed_at timestamptz,
    reward_credited boolean not null default false,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    unique (task_id, user_id)
);

-- ---------------------------------------------------------------------------
-- 5. Surveys, Questions & Responses
-- ---------------------------------------------------------------------------
create table if not exists public.surveys (
    id text primary key,
    task_id text unique references public.tasks(id) on delete set null,
    title text not null,
    description text not null default '',
    reward_points integer not null default 0 check (reward_points >= 0),
    reward_cash_cents bigint not null default 0 check (reward_cash_cents >= 0),
    estimated_minutes integer not null default 5 check (estimated_minutes > 0),
    status text not null default 'DRAFT' check (status in ('DRAFT', 'PUBLISHED', 'PAUSED', 'CLOSED')),
    created_by uuid references public.profiles(id) on delete set null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create table if not exists public.survey_questions (
    id uuid primary key default gen_random_uuid(),
    survey_id text not null references public.surveys(id) on delete cascade,
    position integer not null default 0,
    prompt text not null,
    helper_text text,
    question_type text not null check (question_type in ('SINGLE_CHOICE', 'MULTI_CHOICE', 'RATING_SCALE', 'SHORT_TEXT')),
    options jsonb not null default '[]'::jsonb,
    is_required boolean not null default true,
    created_at timestamptz not null default now()
);

create index if not exists idx_survey_questions_survey on public.survey_questions(survey_id, position);

create table if not exists public.survey_responses (
    id uuid primary key default gen_random_uuid(),
    survey_id text not null references public.surveys(id) on delete cascade,
    user_id uuid not null references public.profiles(id) on delete cascade,
    answers jsonb not null default '{}'::jsonb,
    status text not null default 'SUBMITTED' check (status in ('SUBMITTED', 'APPROVED', 'REJECTED')),
    review_note text,
    reviewed_by uuid references public.profiles(id) on delete set null,
    reviewed_at timestamptz,
    reward_credited boolean not null default false,
    created_at timestamptz not null default now(),
    unique (survey_id, user_id)
);

-- ---------------------------------------------------------------------------
-- 6. Rewards Catalog & Redemptions
-- ---------------------------------------------------------------------------
create table if not exists public.rewards_catalog (
    id text primary key,
    title text not null,
    provider text not null,
    category text not null check (category in ('FEATURED', 'GIFT_CARDS', 'CASH', 'PROMOTIONS')),
    description text not null default '',
    required_points integer not null check (required_points > 0),
    value_cents bigint not null check (value_cents >= 0),
    inventory_count integer check (inventory_count is null or inventory_count >= 0),
    is_available boolean not null default true,
    is_featured boolean not null default false,
    tag text,
    icon_key text not null default 'gift',
    image_path text,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create table if not exists public.reward_redemptions (
    id uuid primary key default gen_random_uuid(),
    idempotency_key text not null unique,
    user_id uuid not null references public.profiles(id) on delete cascade,
    reward_id text not null references public.rewards_catalog(id) on delete restrict,
    points_spent integer not null check (points_spent > 0),
    cash_converted_cents bigint not null default 0 check (cash_converted_cents >= 0),
    status text not null default 'COMPLETED' check (status in ('PENDING', 'COMPLETED', 'CANCELLED')),
    created_at timestamptz not null default now()
);

create index if not exists idx_redemptions_user on public.reward_redemptions(user_id, created_at desc);

-- ---------------------------------------------------------------------------
-- 7. Simulated Withdrawal Requests (Real Payouts Disabled)
-- ---------------------------------------------------------------------------
create table if not exists public.withdrawal_requests (
    id uuid primary key default gen_random_uuid(),
    idempotency_key text not null unique,
    reference_code text not null unique,
    user_id uuid not null references public.profiles(id) on delete cascade,
    method_id text not null,
    method_name text not null,
    amount_cents bigint not null check (amount_cents > 0),
    fee_cents bigint not null default 0 check (fee_cents >= 0),
    total_debit_cents bigint not null check (total_debit_cents = amount_cents + fee_cents),
    status text not null default 'PENDING'
        check (status in ('PENDING', 'APPROVED_SIMULATED', 'REJECTED', 'FAILED')),
    is_simulated boolean not null default true check (is_simulated = true),
    review_note text,
    reviewed_by uuid references public.profiles(id) on delete set null,
    reviewed_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create index if not exists idx_withdrawals_status on public.withdrawal_requests(status, created_at desc);

-- ---------------------------------------------------------------------------
-- 8. Notifications & Campaigns
-- ---------------------------------------------------------------------------
create table if not exists public.notification_campaigns (
    id uuid primary key default gen_random_uuid(),
    title text not null,
    body text not null,
    category text not null default 'OFFERS'
        check (category in ('REWARDS', 'TASKS', 'OFFERS', 'WITHDRAWALS', 'ACCOUNT', 'ACHIEVEMENTS')),
    target_audience text not null default 'ALL'
        check (target_audience in ('ALL', 'ACTIVE_ONLY', 'STAFF_ONLY', 'SPECIFIC_USER')),
    target_user_id uuid references public.profiles(id) on delete set null,
    status text not null default 'DRAFT' check (status in ('DRAFT', 'SENT', 'CANCELLED')),
    created_by uuid references public.profiles(id) on delete set null,
    sent_at timestamptz,
    created_at timestamptz not null default now()
);

create table if not exists public.notifications (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.profiles(id) on delete cascade,
    campaign_id uuid references public.notification_campaigns(id) on delete set null,
    category text not null default 'ACCOUNT'
        check (category in ('REWARDS', 'TASKS', 'OFFERS', 'WITHDRAWALS', 'ACCOUNT', 'ACHIEVEMENTS')),
    title text not null,
    description text not null,
    is_unread boolean not null default true,
    created_at timestamptz not null default now()
);

create index if not exists idx_notifications_user on public.notifications(user_id, created_at desc);

-- ---------------------------------------------------------------------------
-- 9. Support Tickets & Replies
-- ---------------------------------------------------------------------------
create table if not exists public.support_tickets (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.profiles(id) on delete cascade,
    subject text not null,
    category text not null default 'GENERAL'
        check (category in ('GENERAL', 'WITHDRAWAL', 'TASK_DISPUTE', 'REWARD', 'ACCOUNT', 'REPORT')),
    priority text not null default 'NORMAL' check (priority in ('LOW', 'NORMAL', 'HIGH', 'URGENT')),
    status text not null default 'OPEN' check (status in ('OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED')),
    assigned_to uuid references public.profiles(id) on delete set null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create table if not exists public.support_messages (
    id uuid primary key default gen_random_uuid(),
    ticket_id uuid not null references public.support_tickets(id) on delete cascade,
    sender_id uuid not null references public.profiles(id) on delete cascade,
    is_staff_reply boolean not null default false,
    body text not null,
    attachment_path text,
    created_at timestamptz not null default now()
);

create index if not exists idx_support_messages_ticket on public.support_messages(ticket_id, created_at asc);

-- ---------------------------------------------------------------------------
-- 10. Fraud & Risk Reports
-- ---------------------------------------------------------------------------
create table if not exists public.fraud_reports (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.profiles(id) on delete cascade,
    report_type text not null,
    severity text not null default 'MEDIUM' check (severity in ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    status text not null default 'OPEN' check (status in ('OPEN', 'INVESTIGATING', 'RESOLVED', 'DISMISSED')),
    summary text not null,
    evidence jsonb not null default '{}'::jsonb,
    resolution_note text,
    assigned_to uuid references public.profiles(id) on delete set null,
    resolved_by uuid references public.profiles(id) on delete set null,
    resolved_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

-- ---------------------------------------------------------------------------
-- 11. Platform Settings & Immutable Audit Logs
-- ---------------------------------------------------------------------------
create table if not exists public.platform_settings (
    id integer primary key default 1 check (id = 1),
    points_per_usd integer not null default 100 check (points_per_usd > 0),
    min_withdrawal_cents bigint not null default 500 check (min_withdrawal_cents >= 0),
    max_withdrawal_cents bigint not null default 50000 check (max_withdrawal_cents >= min_withdrawal_cents),
    bank_fee_threshold_cents bigint not null default 2500 check (bank_fee_threshold_cents >= 0),
    bank_under_threshold_fee_cents bigint not null default 50 check (bank_under_threshold_fee_cents >= 0),
    enabled_currencies jsonb not null default '["USD","EUR","GBP","AED"]'::jsonb,
    maintenance_mode boolean not null default false,
    real_payments_enabled boolean not null default false check (real_payments_enabled = false),
    updated_by uuid references public.profiles(id) on delete set null,
    updated_at timestamptz not null default now()
);

create table if not exists public.audit_logs (
    id uuid primary key default gen_random_uuid(),
    actor_id uuid references public.profiles(id) on delete set null,
    actor_email text,
    action text not null,
    target_type text not null,
    target_id text,
    details jsonb not null default '{}'::jsonb,
    created_at timestamptz not null default now()
);

create index if not exists idx_audit_logs_created on public.audit_logs(created_at desc);

-- ---------------------------------------------------------------------------
-- 12. Helper Trigger for updated_at & Auto-Profile Creation
-- ---------------------------------------------------------------------------
create or replace function public.touch_updated_at()
returns trigger language plpgsql as $$
begin
    new.updated_at = now();
    return new;
end;
$$;

drop trigger if exists trg_profiles_updated on public.profiles;
create trigger trg_profiles_updated before update on public.profiles
    for each row execute function public.touch_updated_at();

drop trigger if exists trg_tasks_updated on public.tasks;
create trigger trg_tasks_updated before update on public.tasks
    for each row execute function public.touch_updated_at();

drop trigger if exists trg_rewards_updated on public.rewards_catalog;
create trigger trg_rewards_updated before update on public.rewards_catalog
    for each row execute function public.touch_updated_at();

drop trigger if exists trg_withdrawals_updated on public.withdrawal_requests;
create trigger trg_withdrawals_updated before update on public.withdrawal_requests
    for each row execute function public.touch_updated_at();

drop trigger if exists trg_support_tickets_updated on public.support_tickets;
create trigger trg_support_tickets_updated before update on public.support_tickets
    for each row execute function public.touch_updated_at();

drop trigger if exists trg_fraud_reports_updated on public.fraud_reports;
create trigger trg_fraud_reports_updated before update on public.fraud_reports
    for each row execute function public.touch_updated_at();

-- Prevent mutations or deletes on immutable financial ledger and audit logs
create or replace function public.prevent_immutable_mutation()
returns trigger language plpgsql as $$
begin
    raise exception 'Table % is append-only; rows cannot be modified or deleted.', tg_table_name;
end;
$$;

drop trigger if exists trg_ledger_immutable on public.wallet_ledger_entries;
create trigger trg_ledger_immutable before update or delete on public.wallet_ledger_entries
    for each row execute function public.prevent_immutable_mutation();

drop trigger if exists trg_audit_immutable on public.audit_logs;
create trigger trg_audit_immutable before update or delete on public.audit_logs
    for each row execute function public.prevent_immutable_mutation();

-- Provision profile + wallet on auth.users signup (NEVER assigns staff roles!)
create or replace function public.handle_new_auth_user()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
    insert into public.profiles (id, email, full_name)
    values (
        new.id,
        new.email,
        coalesce(nullif(trim(new.raw_user_meta_data ->> 'full_name'), ''), split_part(new.email, '@', 1))
    )
    on conflict (id) do nothing;

    insert into public.wallet_accounts (user_id)
    values (new.id)
    on conflict (user_id) do nothing;

    return new;
end;
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
    after insert on auth.users
    for each row execute function public.handle_new_auth_user();

-- ---------------------------------------------------------------------------
-- 13. Storage Buckets (Images & Proof Attachments)
-- ---------------------------------------------------------------------------
insert into storage.buckets (id, name, public)
values
    ('amberly-public-assets', 'amberly-public-assets', true),
    ('amberly-private-attachments', 'amberly-private-attachments', false)
on conflict (id) do nothing;
