-- Amberly Atomic Support Ticket Creation RPC
-- Version: 20261229000500
-- Rules:
--   * Sequential migration (does NOT modify any previously applied migration).
--   * Creates support_tickets + initial support_messages row inside a single transaction.
--   * If either insert or validation fails, PostgreSQL rolls back the entire transaction.
--   * Enforces authenticated caller ownership and non-staff sender identity.
--   * Do NOT apply directly to production; verify on staging first.

create or replace function public.create_support_ticket_atomic(
    p_subject text,
    p_message text,
    p_category text default 'GENERAL',
    p_priority text default 'NORMAL'
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_uid uuid := auth.uid();
    v_subject text := trim(coalesce(p_subject, ''));
    v_message text := trim(coalesce(p_message, ''));
    v_category text := upper(trim(coalesce(nullif(p_category, ''), 'GENERAL')));
    v_priority text := upper(trim(coalesce(nullif(p_priority, ''), 'NORMAL')));
    v_ticket_id uuid;
    v_message_id uuid;
begin
    if v_uid is null then
        raise exception 'Authentication required';
    end if;

    if length(v_subject) = 0 then
        raise exception 'Ticket subject is required.';
    end if;
    if length(v_subject) > 160 then
        raise exception 'Ticket subject must be 160 characters or fewer.';
    end if;

    if length(v_message) = 0 then
        raise exception 'Initial message is required.';
    end if;
    if length(v_message) > 4000 then
        raise exception 'Initial message must be 4000 characters or fewer.';
    end if;

    if v_category not in ('GENERAL', 'WITHDRAWAL', 'TASK_DISPUTE', 'REWARD', 'ACCOUNT', 'REPORT') then
        raise exception 'Invalid ticket category: %', v_category;
    end if;
    if v_priority not in ('LOW', 'NORMAL', 'HIGH', 'URGENT') then
        raise exception 'Invalid ticket priority: %', v_priority;
    end if;

    insert into public.support_tickets (
        user_id,
        subject,
        category,
        priority,
        status
    ) values (
        v_uid,
        v_subject,
        v_category,
        v_priority,
        'OPEN'
    )
    returning id into v_ticket_id;

    insert into public.support_messages (
        ticket_id,
        sender_id,
        is_staff_reply,
        body
    ) values (
        v_ticket_id,
        v_uid,
        false,
        v_message
    )
    returning id into v_message_id;

    return jsonb_build_object(
        'status', 'CREATED',
        'ticket_id', v_ticket_id,
        'message_id', v_message_id
    );
end;
$$;

revoke all on function public.create_support_ticket_atomic(text, text, text, text) from public;
revoke all on function public.create_support_ticket_atomic(text, text, text, text) from anon;
grant execute on function public.create_support_ticket_atomic(text, text, text, text) to authenticated;
