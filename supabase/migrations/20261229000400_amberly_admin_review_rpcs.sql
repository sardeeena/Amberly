-- Amberly Survey, Submission Review, Settings & Analytics RPCs
-- Version: 20261229000400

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
    v_survey public.surveys%rowtype;
    v_resp_id uuid;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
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

    if p_approve then
        v_new_status := 'APPROVED';
        v_points := case when v_task.grant_type in ('POINTS_ONLY', 'POINTS_AND_CASH') then v_task.reward_points else 0 end;
        v_cash := case when v_task.grant_type in ('CASH_ONLY', 'POINTS_AND_CASH') then v_task.reward_cash_cents else 0 end;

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

    if p_approve then
        v_new_status := 'APPROVED';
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

    perform public.write_audit_log(
        'SURVEY_RESPONSE_' || v_new_status, 'survey_response', p_response_id::text,
        jsonb_build_object('survey_id', v_resp.survey_id, 'note', p_note)
    );
    return jsonb_build_object('status', v_new_status);
end;
$$;

create or replace function public.admin_get_analytics_series(p_days integer default 7)
returns jsonb
language plpgsql
stable
security definer
set search_path = public
as $$
declare
    v_days integer := least(greatest(coalesce(p_days, 7), 1), 90);
begin
    if not public.has_permission('ANALYTICS_VIEW') then
        raise exception 'Permission denied: ANALYTICS_VIEW required';
    end if;

    return jsonb_build_object(
        'days', v_days,
        'daily_signups', (
            select coalesce(jsonb_agg(jsonb_build_object('day', d.day::text, 'count', coalesce(c.cnt, 0)) order by d.day), '[]'::jsonb)
              from generate_series(current_date - (v_days - 1), current_date, interval '1 day') as d(day)
              left join (
                  select date_trunc('day', created_at)::date as day, count(*) as cnt
                    from public.profiles
                   where created_at >= current_date - (v_days - 1)
                   group by 1
              ) c on c.day = d.day::date
        ),
        'daily_cash_credited_cents', (
            select coalesce(jsonb_agg(jsonb_build_object('day', d.day::text, 'cents', coalesce(c.total, 0)) order by d.day), '[]'::jsonb)
              from generate_series(current_date - (v_days - 1), current_date, interval '1 day') as d(day)
              left join (
                  select date_trunc('day', created_at)::date as day, sum(greatest(0, amount_cents)) as total
                    from public.wallet_ledger_entries
                   where created_at >= current_date - (v_days - 1)
                   group by 1
              ) c on c.day = d.day::date
        ),
        'redemptions_by_category', (
            select coalesce(jsonb_agg(jsonb_build_object('category', r.category, 'count', count(*))), '[]'::jsonb)
              from public.reward_redemptions rr
              join public.rewards_catalog r on r.id = rr.reward_id
             group by r.category
        )
    );
end;
$$;
