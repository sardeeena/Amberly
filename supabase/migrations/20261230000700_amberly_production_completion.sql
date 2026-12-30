-- ============================================================================
-- Amberly Production Completion Migration (20261230000700)
-- Sequential migration — does NOT modify 20261229000100..20261229000600.
-- Adds:
--   1. Database-managed `payment_methods` catalog + server-validated withdrawal fees/limits.
--   2. `device_tokens` & `notification_deliveries` for FCM push notifications.
--   3. `support_attachments` metadata + Storage bucket MIME/size limits + delete policies.
--   4. `account_deletion_requests` & append-only `retained_financial_records` for safe
--      account deletion preserving immutable financial history.
--   5. Tightened REVOKE/GRANT & `SET search_path = public, pg_temp`.
-- NOTE: Keep `real_payments_enabled = false`. Do NOT deploy automatically.
-- ============================================================================

-- 1. Database-managed Payment Methods Catalog
create table if not exists public.payment_methods (
    id text primary key,
    display_name text not null,
    description text not null default '',
    processing_time text not null default '1-3 business days',
    currency text not null default 'USD',
    enabled boolean not null default true,
    flat_fee_cents bigint not null default 0 check (flat_fee_cents >= 0),
    under_threshold_cents bigint not null default 0 check (under_threshold_cents >= 0),
    under_threshold_fee_cents bigint not null default 0 check (under_threshold_fee_cents >= 0),
    min_withdrawal_cents bigint not null default 500 check (min_withdrawal_cents > 0),
    max_withdrawal_cents bigint not null default 50000 check (max_withdrawal_cents >= min_withdrawal_cents),
    sort_order integer not null default 0,
    icon_key text not null default 'bank',
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

drop trigger if exists trg_payment_methods_updated_at on public.payment_methods;
create trigger trg_payment_methods_updated_at
    before update on public.payment_methods
    for each row execute function public.touch_updated_at();

alter table public.payment_methods enable row level security;

drop policy if exists payment_methods_read_enabled on public.payment_methods;
create policy payment_methods_read_enabled
    on public.payment_methods for select
    to authenticated
    using (enabled = true or public.has_permission('SETTINGS_MANAGE'));

drop policy if exists payment_methods_admin_manage on public.payment_methods;
create policy payment_methods_admin_manage
    on public.payment_methods for all
    to authenticated
    using (public.has_permission('SETTINGS_MANAGE'))
    with check (public.has_permission('SETTINGS_MANAGE'));

insert into public.payment_methods (
    id, display_name, description, processing_time, currency, enabled,
    flat_fee_cents, under_threshold_cents, under_threshold_fee_cents,
    min_withdrawal_cents, max_withdrawal_cents, sort_order, icon_key
) values
    ('pm_paypal', 'PayPal', 'Instant transfer to your verified PayPal email', 'Within 24 hours', 'USD', true, 0, 0, 0, 500, 50000, 1, 'paypal'),
    ('pm_bank', 'Bank Transfer', 'Direct deposit to your linked bank account', '1–3 business days', 'USD', true, 0, 2500, 50, 1000, 100000, 2, 'bank'),
    ('pm_gift', 'Digital Gift Card', 'Delivered instantly to your Amberly inbox', 'Instant delivery', 'USD', true, 0, 0, 0, 500, 25000, 3, 'gift'),
    ('pm_virtual', 'Virtual Prepaid Card', 'Spend online worldwide wherever cards are accepted', 'Within 24 hours', 'USD', true, 25, 0, 0, 1000, 50000, 4, 'card')
on conflict (id) do nothing;

-- Update request_withdrawal_atomic to validate enabled payment_methods & compute fees server-side
create or replace function public.request_withdrawal_atomic(
    p_method_id text,
    p_method_name text,
    p_amount_cents bigint,
    p_idempotency_key text
)
returns jsonb
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
    v_uid uuid := auth.uid();
    v_settings public.platform_settings%rowtype;
    v_method public.payment_methods%rowtype;
    v_wallet public.wallet_accounts%rowtype;
    v_profile public.profiles%rowtype;
    v_fee_cents bigint := 0;
    v_min_cents bigint;
    v_max_cents bigint;
    v_total_debit bigint;
    v_ref text;
    v_req_id uuid;
begin
    if v_uid is null then
        raise exception 'Authentication required';
    end if;

    if p_idempotency_key is null or length(trim(p_idempotency_key)) < 4 then
        raise exception 'Valid idempotency key is required.';
    end if;

    if p_amount_cents is null or p_amount_cents <= 0 then
        raise exception 'Withdrawal amount must be positive.';
    end if;

    select * into v_profile from public.profiles where id = v_uid;
    if not found or v_profile.account_status <> 'ACTIVE' then
        raise exception 'Withdrawals are paused for this account status.';
    end if;

    if exists (select 1 from public.withdrawal_requests where idempotency_key = p_idempotency_key) then
        return jsonb_build_object('status', 'DUPLICATE_IGNORED', 'message', 'Duplicate withdrawal request blocked.');
    end if;

    select * into v_settings from public.platform_settings where id = 1;
    if v_settings.maintenance_mode then
        raise exception 'Platform maintenance is active. Withdrawals are temporarily paused.';
    end if;

    select * into v_method from public.payment_methods where id = p_method_id;
    if not found or not v_method.enabled then
        raise exception 'Selected payment method is unavailable or disabled.';
    end if;

    v_min_cents := greatest(v_method.min_withdrawal_cents, v_settings.min_withdrawal_cents);
    v_max_cents := least(v_method.max_withdrawal_cents, v_settings.max_withdrawal_cents);

    if p_amount_cents < v_min_cents then
        raise exception 'Amount is below the minimum withdrawal limit (% cents).', v_min_cents;
    end if;
    if p_amount_cents > v_max_cents then
        raise exception 'Amount exceeds the maximum withdrawal limit (% cents).', v_max_cents;
    end if;

    -- Server-authoritative fee calculation from payment_methods catalog
    if v_method.flat_fee_cents > 0 then
        v_fee_cents := v_method.flat_fee_cents;
    elsif v_method.under_threshold_cents > 0 and p_amount_cents < v_method.under_threshold_cents then
        v_fee_cents := v_method.under_threshold_fee_cents;
    end if;

    v_total_debit := p_amount_cents + v_fee_cents;

    select * into v_wallet from public.wallet_accounts where user_id = v_uid for update;
    if not found or v_wallet.available_cash_cents < v_total_debit then
        raise exception 'Insufficient available cash balance including fees.';
    end if;

    v_ref := 'AMB-' || lpad(v_wallet.withdrawal_sequence::text, 6, '0');

    insert into public.withdrawal_requests (
        idempotency_key, reference_code, user_id, method_id, method_name,
        amount_cents, fee_cents, total_debit_cents, status, is_simulated
    ) values (
        p_idempotency_key, v_ref, v_uid, v_method.id, v_method.display_name,
        p_amount_cents, v_fee_cents, v_total_debit, 'PENDING', true
    ) returning id into v_req_id;

    insert into public.wallet_ledger_entries (
        user_id, idempotency_key, entry_type, status, title, subtitle,
        points_delta, amount_cents, fee_cents, reference_code, created_by
    ) values (
        v_uid, p_idempotency_key, 'WITHDRAWAL', 'PENDING',
        v_method.display_name || ' Withdrawal Request',
        'Ref ' || v_ref || ' · Awaiting staff review',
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
        'fee_cents', v_fee_cents,
        'total_debit_cents', v_total_debit
    );
end;
$$;

revoke all on function public.request_withdrawal_atomic(text, text, bigint, text) from public, anon;
grant execute on function public.request_withdrawal_atomic(text, text, bigint, text) to authenticated;

-- 2. FCM Device Tokens & Push Delivery Tracking
create table if not exists public.device_tokens (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.profiles(id) on delete cascade,
    token text not null unique,
    platform text not null default 'ANDROID' check (platform in ('ANDROID', 'IOS', 'WEB')),
    app_version text not null default '1.1.0',
    is_active boolean not null default true,
    last_seen_at timestamptz not null default now(),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create index if not exists idx_device_tokens_user_active
    on public.device_tokens (user_id, is_active);

drop trigger if exists trg_device_tokens_updated_at on public.device_tokens;
create trigger trg_device_tokens_updated_at
    before update on public.device_tokens
    for each row execute function public.touch_updated_at();

alter table public.device_tokens enable row level security;

drop policy if exists device_tokens_owner_select on public.device_tokens;
create policy device_tokens_owner_select
    on public.device_tokens for select
    to authenticated
    using (user_id = auth.uid() or public.has_permission('CAMPAIGNS_MANAGE'));

drop policy if exists device_tokens_owner_insert on public.device_tokens;
create policy device_tokens_owner_insert
    on public.device_tokens for insert
    to authenticated
    with check (user_id = auth.uid());

drop policy if exists device_tokens_owner_update on public.device_tokens;
create policy device_tokens_owner_update
    on public.device_tokens for update
    to authenticated
    using (user_id = auth.uid())
    with check (user_id = auth.uid());

drop policy if exists device_tokens_owner_delete on public.device_tokens;
create policy device_tokens_owner_delete
    on public.device_tokens for delete
    to authenticated
    using (user_id = auth.uid());

create table if not exists public.notification_deliveries (
    id uuid primary key default gen_random_uuid(),
    campaign_id uuid references public.notification_campaigns(id) on delete set null,
    user_id uuid not null references public.profiles(id) on delete cascade,
    token_id uuid references public.device_tokens(id) on delete set null,
    status text not null check (status in ('SENT', 'FAILED', 'TOKEN_INVALID', 'SKIPPED')),
    error_code text,
    error_message text,
    created_at timestamptz not null default now()
);

create index if not exists idx_notification_deliveries_campaign
    on public.notification_deliveries (campaign_id, created_at desc);

alter table public.notification_deliveries enable row level security;

drop policy if exists notification_deliveries_staff_read on public.notification_deliveries;
create policy notification_deliveries_staff_read
    on public.notification_deliveries for select
    to authenticated
    using (user_id = auth.uid() or public.has_permission('CAMPAIGNS_MANAGE'));

-- 3. Support Attachments Metadata + Storage Bucket Hardening
create table if not exists public.support_attachments (
    id uuid primary key default gen_random_uuid(),
    ticket_id uuid not null references public.support_tickets(id) on delete cascade,
    user_id uuid not null references public.profiles(id) on delete cascade,
    storage_path text not null unique,
    file_name text not null,
    mime_type text not null check (mime_type in ('image/jpeg', 'image/png', 'image/webp', 'application/pdf')),
    size_bytes bigint not null check (size_bytes > 0 and size_bytes <= 5242880),
    created_at timestamptz not null default now()
);

create index if not exists idx_support_attachments_ticket
    on public.support_attachments (ticket_id, created_at desc);

alter table public.support_attachments enable row level security;

drop policy if exists support_attachments_select on public.support_attachments;
create policy support_attachments_select
    on public.support_attachments for select
    to authenticated
    using (user_id = auth.uid() or public.has_permission('SUPPORT_VIEW'));

drop policy if exists support_attachments_insert on public.support_attachments;
create policy support_attachments_insert
    on public.support_attachments for insert
    to authenticated
    with check (
        user_id = auth.uid()
        and storage_path like (auth.uid()::text || '/%')
        and exists (
            select 1 from public.support_tickets t
            where t.id = ticket_id and t.user_id = auth.uid()
        )
    );

drop policy if exists support_attachments_delete on public.support_attachments;
create policy support_attachments_delete
    on public.support_attachments for delete
    to authenticated
    using (user_id = auth.uid() or public.has_permission('SUPPORT_MANAGE'));

-- Enforce MIME allowlist & 5 MiB limit directly on Storage buckets
update storage.buckets
   set file_size_limit = 5242880,
       allowed_mime_types = array['image/jpeg', 'image/png', 'image/webp', 'application/pdf']
 where id in ('amberly-public-assets', 'amberly-private-attachments');

drop policy if exists private_attachments_owner_delete on storage.objects;
create policy private_attachments_owner_delete
    on storage.objects for delete
    to authenticated
    using (
        bucket_id = 'amberly-private-attachments'
        and (
            (storage.foldername(name))[1] = auth.uid()::text
            or public.has_permission('SUPPORT_MANAGE')
        )
    );

drop policy if exists public_assets_staff_delete on storage.objects;
create policy public_assets_staff_delete
    on storage.objects for delete
    to authenticated
    using (
        bucket_id = 'amberly-public-assets'
        and public.has_permission('TASKS_MANAGE')
    );

-- 4. Account Deletion Requests & Retained Financial Audit Records
create table if not exists public.account_deletion_requests (
    id uuid primary key default gen_random_uuid(),
    user_id uuid references public.profiles(id) on delete set null,
    account_hash text not null,
    status text not null default 'REQUESTED' check (status in ('REQUESTED', 'COMPLETED', 'FAILED')),
    reason text not null default '',
    error_message text,
    requested_at timestamptz not null default now(),
    completed_at timestamptz
);

create index if not exists idx_account_deletion_requests_user
    on public.account_deletion_requests (user_id, requested_at desc);

alter table public.account_deletion_requests enable row level security;

drop policy if exists account_deletion_requests_read on public.account_deletion_requests;
create policy account_deletion_requests_read
    on public.account_deletion_requests for select
    to authenticated
    using (user_id = auth.uid() or public.has_permission('USERS_VIEW'));

create table if not exists public.retained_financial_records (
    id uuid primary key default gen_random_uuid(),
    account_hash text not null,
    source_table text not null check (source_table in ('wallet_ledger_entries', 'withdrawal_requests', 'reward_redemptions')),
    source_id text not null,
    amount_cents bigint not null default 0,
    fee_cents bigint not null default 0,
    points_delta bigint not null default 0,
    status text not null,
    recorded_at timestamptz not null,
    archived_at timestamptz not null default now(),
    unique (source_table, source_id)
);

drop trigger if exists trg_retained_financial_records_immutable on public.retained_financial_records;
create trigger trg_retained_financial_records_immutable
    before update or delete on public.retained_financial_records
    for each row execute function public.prevent_immutable_mutation();

alter table public.retained_financial_records enable row level security;

drop policy if exists retained_financial_records_audit_read on public.retained_financial_records;
create policy retained_financial_records_audit_read
    on public.retained_financial_records for select
    to authenticated
    using (public.has_permission('AUDIT_VIEW'));

-- 5. Tight Least-Privilege Grants
revoke all on table public.payment_methods from public, anon;
grant select, insert, update, delete on table public.payment_methods to authenticated;

revoke all on table public.device_tokens from public, anon;
grant select, insert, update, delete on table public.device_tokens to authenticated;

revoke all on table public.notification_deliveries from public, anon;
grant select on table public.notification_deliveries to authenticated;

revoke all on table public.support_attachments from public, anon;
grant select, insert, delete on table public.support_attachments to authenticated;

revoke all on table public.account_deletion_requests from public, anon;
grant select on table public.account_deletion_requests to authenticated;

revoke all on table public.retained_financial_records from public, anon;
grant select on table public.retained_financial_records to authenticated;
