-- ============================================================================
-- Amberly Security & Account Deletion Integrity Fixes (20261230000800)
-- Sequential migration — does NOT modify 20261229000100..20261230000700.
-- Fixes:
--   1. Account deletion deadlock: `wallet_ledger_entries.user_id` had ON DELETE CASCADE
--      while `trg_ledger_immutable` blocked DELETE/UPDATE, and `audit_logs.actor_id`
--      had ON DELETE SET NULL while `trg_audit_immutable` blocked UPDATE.
--      Switching financial FKs to ON DELETE SET NULL and using narrowly scoped
--      anonymization-only trigger guards preserves 100% immutable financial/audit
--      records while allowing `auth.admin.deleteUser(uid)` to succeed cleanly.
--   2. Shared-device FCM token switch: adds `register_device_token(...)` SECURITY DEFINER
--      RPC so a new authenticated user signing in on the same device can safely reassign
--      the UNIQUE FCM token without hitting RLS update conflicts against the prior owner.
--   3. `request_withdrawal_atomic`: locks `wallet_accounts` FOR UPDATE before checking
--      idempotency, enforces max idempotency-key length, and validates key ownership so
--      one user cannot probe another user's idempotency keys.
-- NOTE: Keep `real_payments_enabled = false`. Do NOT deploy automatically.
-- ============================================================================

-- 1. Preserve immutable financial rows on auth user deletion via anonymization (user_id -> NULL)
alter table public.wallet_ledger_entries alter column user_id drop not null;
alter table public.wallet_ledger_entries drop constraint if exists wallet_ledger_entries_user_id_fkey;
alter table public.wallet_ledger_entries
    add constraint wallet_ledger_entries_user_id_fkey
    foreign key (user_id) references public.profiles(id) on delete set null;

alter table public.withdrawal_requests alter column user_id drop not null;
alter table public.withdrawal_requests drop constraint if exists withdrawal_requests_user_id_fkey;
alter table public.withdrawal_requests
    add constraint withdrawal_requests_user_id_fkey
    foreign key (user_id) references public.profiles(id) on delete set null;

alter table public.reward_redemptions alter column user_id drop not null;
alter table public.reward_redemptions drop constraint if exists reward_redemptions_user_id_fkey;
alter table public.reward_redemptions
    add constraint reward_redemptions_user_id_fkey
    foreign key (user_id) references public.profiles(id) on delete set null;

-- Narrow trigger guard for wallet_ledger_entries:
-- Blocks ALL deletes and ALL financial/metadata updates; permits UPDATE solely when
-- FK `ON DELETE SET NULL` nulls `user_id` or `created_by` for a deleted profile row.
create or replace function public.prevent_ledger_mutation()
returns trigger
language plpgsql
security definer
set search_path = public, pg_temp
as $$
begin
    if tg_op = 'UPDATE' then
        if (
            old.id is not distinct from new.id
            and old.idempotency_key is not distinct from new.idempotency_key
            and old.entry_type is not distinct from new.entry_type
            and old.status is not distinct from new.status
            and old.title is not distinct from new.title
            and old.subtitle is not distinct from new.subtitle
            and old.points_delta is not distinct from new.points_delta
            and old.amount_cents is not distinct from new.amount_cents
            and old.fee_cents is not distinct from new.fee_cents
            and old.reference_code is not distinct from new.reference_code
            and old.metadata is not distinct from new.metadata
            and old.created_at is not distinct from new.created_at
            and (
                new.user_id is not distinct from old.user_id
                or (
                    old.user_id is not null
                    and new.user_id is null
                    and not exists (select 1 from public.profiles where id = old.user_id)
                )
            )
            and (
                new.created_by is not distinct from old.created_by
                or (
                    old.created_by is not null
                    and new.created_by is null
                    and not exists (select 1 from public.profiles where id = old.created_by)
                )
            )
        ) then
            return new;
        end if;
    end if;

    raise exception 'Table % is append-only; rows cannot be modified or deleted.', tg_table_name;
end;
$$;

drop trigger if exists trg_ledger_immutable on public.wallet_ledger_entries;
create trigger trg_ledger_immutable
    before update or delete on public.wallet_ledger_entries
    for each row execute function public.prevent_ledger_mutation();

-- Narrow trigger guard for audit_logs:
-- Blocks ALL deletes and ALL content updates; permits UPDATE solely when FK
-- `ON DELETE SET NULL` nulls `actor_id` for a deleted profile row.
create or replace function public.prevent_audit_mutation()
returns trigger
language plpgsql
security definer
set search_path = public, pg_temp
as $$
begin
    if tg_op = 'UPDATE' then
        if (
            old.id is not distinct from new.id
            and old.actor_email is not distinct from new.actor_email
            and old.action is not distinct from new.action
            and old.target_type is not distinct from new.target_type
            and old.target_id is not distinct from new.target_id
            and old.details is not distinct from new.details
            and old.created_at is not distinct from new.created_at
            and old.actor_id is not null
            and new.actor_id is null
            and not exists (select 1 from public.profiles where id = old.actor_id)
        ) then
            return new;
        end if;
    end if;

    raise exception 'Table % is append-only; rows cannot be modified or deleted.', tg_table_name;
end;
$$;

drop trigger if exists trg_audit_immutable on public.audit_logs;
create trigger trg_audit_immutable
    before update or delete on public.audit_logs
    for each row execute function public.prevent_audit_mutation();

-- 2. Shared-device-safe FCM device token registration RPC
create or replace function public.register_device_token(
    p_token text,
    p_platform text default 'ANDROID',
    p_app_version text default '1.0'
)
returns jsonb
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
    v_uid uuid := auth.uid();
    v_token text := trim(coalesce(p_token, ''));
    v_platform text := upper(trim(coalesce(p_platform, 'ANDROID')));
    v_app_version text := left(trim(coalesce(p_app_version, '1.0')), 32);
begin
    if v_uid is null then
        raise exception 'Authentication required';
    end if;

    if length(v_token) < 16 or length(v_token) > 4096 then
        raise exception 'Invalid FCM device token length.';
    end if;

    if v_platform not in ('ANDROID', 'IOS', 'WEB') then
        raise exception 'Unsupported push platform.';
    end if;

    insert into public.device_tokens (user_id, token, platform, app_version, is_active, last_seen_at)
    values (v_uid, v_token, v_platform, v_app_version, true, now())
    on conflict (token) do update
       set user_id = v_uid,
           platform = v_platform,
           app_version = v_app_version,
           is_active = true,
           last_seen_at = now(),
           updated_at = now();

    return jsonb_build_object('status', 'REGISTERED');
end;
$$;

revoke all on function public.register_device_token(text, text, text) from public, anon;
grant execute on function public.register_device_token(text, text, text) to authenticated;

-- 3. Tighten request_withdrawal_atomic lock ordering & idempotency ownership check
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
    v_key text := trim(coalesce(p_idempotency_key, ''));
    v_existing_owner uuid;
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

    if length(v_key) < 4 or length(v_key) > 128 then
        raise exception 'Valid idempotency key (4..128 chars) is required.';
    end if;

    if p_amount_cents is null or p_amount_cents <= 0 then
        raise exception 'Withdrawal amount must be positive.';
    end if;

    select * into v_profile from public.profiles where id = v_uid;
    if not found or v_profile.account_status <> 'ACTIVE' then
        raise exception 'Withdrawals are paused for this account status.';
    end if;

    -- Lock wallet FIRST to serialize concurrent withdrawal attempts from the same user.
    select * into v_wallet from public.wallet_accounts where user_id = v_uid for update;
    if not found then
        raise exception 'Wallet account not initialized.';
    end if;

    -- Check idempotency key ownership so callers cannot probe other users' keys.
    select user_id into v_existing_owner
      from public.withdrawal_requests
     where idempotency_key = v_key;
    if found then
        if v_existing_owner is distinct from v_uid then
            raise exception 'Idempotency key conflict.';
        end if;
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

    if v_method.flat_fee_cents > 0 then
        v_fee_cents := v_method.flat_fee_cents;
    elsif v_method.under_threshold_cents > 0 and p_amount_cents < v_method.under_threshold_cents then
        v_fee_cents := v_method.under_threshold_fee_cents;
    end if;

    v_total_debit := p_amount_cents + v_fee_cents;

    if v_wallet.available_cash_cents < v_total_debit then
        raise exception 'Insufficient available cash balance including fees.';
    end if;

    v_ref := 'AMB-' || lpad(v_wallet.withdrawal_sequence::text, 6, '0');

    insert into public.withdrawal_requests (
        idempotency_key, reference_code, user_id, method_id, method_name,
        amount_cents, fee_cents, total_debit_cents, status, is_simulated
    ) values (
        v_key, v_ref, v_uid, v_method.id, v_method.display_name,
        p_amount_cents, v_fee_cents, v_total_debit, 'PENDING', true
    ) returning id into v_req_id;

    insert into public.wallet_ledger_entries (
        user_id, idempotency_key, entry_type, status, title, subtitle,
        points_delta, amount_cents, fee_cents, reference_code, created_by
    ) values (
        v_uid, v_key, 'WITHDRAWAL', 'PENDING',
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
