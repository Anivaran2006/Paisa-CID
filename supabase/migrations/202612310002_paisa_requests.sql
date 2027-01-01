-- Apply after the ledger migration. Only the five public RPCs belong in the API.
begin;

create table paisa_internal.request_plans (
    id uuid primary key,
    owner_id uuid not null references auth.users(id) on delete cascade,
    receiver text,
    cancelled boolean not null default false,
    created_at timestamptz not null default now(),
    check (cancelled or receiver is not null),
    check (length(receiver) <= 128 and
        receiver ~ '^[a-zA-Z0-9]+([._-][a-zA-Z0-9]+)*@[a-zA-Z0-9]+([.-][a-zA-Z0-9]+)*$')
);
create index request_owner on paisa_internal.request_plans (owner_id, created_at);

create table paisa_internal.request_parts (
    id uuid primary key,
    plan_id uuid not null references paisa_internal.request_plans(id) on delete cascade,
    part_no integer not null check (part_no between 1 and 100),
    paise bigint not null check (paise between 1 and 99999999999),
    payer_email text not null check (
        length(payer_email) <= 254 and length(split_part(payer_email, '@', 1)) <= 64 and
        payer_email ~ '^[a-z0-9_+%-]+([.][a-z0-9_+%-]+)*@[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?([.][a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)+$'
    ),
    -- A share may be sent before registration. Bind only on verified login.
    -- A deleted account's old address must not transfer its requests to a new account.
    payer_id uuid,
    reported boolean not null default false,
    finished boolean not null default false,
    created_at timestamptz not null default now(),
    unique (plan_id, part_no),
    unique (plan_id, payer_email)
);
create index request_inbox on paisa_internal.request_parts (payer_email, created_at desc)
    where not finished;

alter table paisa_internal.request_plans enable row level security;
alter table paisa_internal.request_parts enable row level security;
revoke all on paisa_internal.request_plans, paisa_internal.request_parts from public, anon, authenticated;

-- Serializing mutations per organizer protects the quotas and orders cancellation with retries.
create function paisa_internal.request_split(p_plan uuid, p_receiver text, p_parts jsonb)
returns void language plpgsql security definer set search_path = '' as $$
declare
    actor uuid := auth.uid();
    sender text;
    part jsonb;
    target text;
    new_id uuid;
    part_no_in integer;
    amount bigint;
    added integer := 0;
begin
    select lower(btrim(email)) into sender from auth.users
        where id = actor and email_confirmed_at is not null;
    if nullif(sender, '') is null then
        raise exception 'Verify your email first' using errcode = '42501';
    end if;
    if p_plan is null or p_receiver is null or jsonb_typeof(p_parts) is distinct from 'array'
        or pg_column_size(p_parts) > 65536 or jsonb_array_length(p_parts) not between 1 and 100 then
        raise exception 'Invalid split' using errcode = '22023';
    end if;
    perform pg_advisory_xact_lock(hashtextextended(actor::text, 1));
    insert into paisa_internal.request_plans (id, owner_id, receiver)
        values (p_plan, actor, p_receiver) on conflict (id) do nothing;
    if not exists (select from paisa_internal.request_plans where id = p_plan
        and owner_id = actor and receiver = p_receiver and not cancelled) then
        raise exception 'Split unavailable' using errcode = '42501';
    end if;

    if exists (select from jsonb_array_elements(p_parts) x group by (x ->> 'id')::uuid having count(*) > 1) then
        raise exception 'Duplicate part' using errcode = '22023';
    end if;
    for part in select * from jsonb_array_elements(p_parts) loop
        if (jsonb_typeof(part) = 'object' and jsonb_typeof(part->'id') = 'string'
            and jsonb_typeof(part->'email') = 'string'
            and jsonb_typeof(part->'index') = 'number' and jsonb_typeof(part->'paise') = 'number'
            and part - array['id','email','index','paise'] = '{}'::jsonb) is not true then
            raise exception 'Invalid part' using errcode = '22023';
        end if;
        target := lower(btrim(part->>'email'));
        if target = sender then
            raise exception 'Choose a different payer' using errcode = '22023';
        end if;
        new_id := (part->>'id')::uuid;
        part_no_in := (part->>'index')::integer;
        amount := (part->>'paise')::bigint;
        insert into paisa_internal.request_parts (id, plan_id, part_no, paise, payer_email)
            values (new_id, p_plan, part_no_in, amount, target) on conflict do nothing;
        if found then
            added := added + 1;
        elsif not exists (select from paisa_internal.request_parts where id = new_id
            and plan_id = p_plan and part_no = part_no_in and paise = amount and payer_email = target) then
            -- No failed unique constraint details may leak another payer's address.
            raise exception 'Conflicting assignment' using errcode = '22023';
        end if;
    end loop;
    if added > 0 then
        if exists (select from paisa_internal.request_parts where plan_id = p_plan
            having sum(paise) > 99999999999 or max(paise) - min(paise) > 1) then
            raise exception 'Invalid split amounts' using errcode = '22023';
        end if;
        if (select count(*) from paisa_internal.request_parts r
            join paisa_internal.request_plans p on p.id = r.plan_id
            where p.owner_id = actor and r.created_at > now() - interval '24 hours') > 1000 then
            raise exception 'Request limit reached' using errcode = 'P0001';
        end if;
    end if;
end;
$$;

create function paisa_internal.my_requests()
returns table(id uuid, "index" integer, paise bigint, receiver text)
language plpgsql security definer set search_path = '' as $$
declare
    actor uuid := auth.uid();
    address text;
begin
    select lower(btrim(u.email)) into address from auth.users u
        where u.id = actor and u.email_confirmed_at is not null;
    if nullif(address, '') is null then return; end if;
    update paisa_internal.request_parts r set payer_id = actor
        from paisa_internal.request_plans p
        where p.id = r.plan_id and p.owner_id <> actor and not p.cancelled
            and not r.finished and r.payer_email = address and r.payer_id is null;
    return query select r.id, r.part_no, r.paise, p.receiver
        from paisa_internal.request_parts r join paisa_internal.request_plans p on p.id = r.plan_id
        where r.payer_id = actor and r.payer_email = address and p.owner_id <> actor
            and not p.cancelled and not r.finished and not r.reported
        order by r.created_at desc, r.id;
end;
$$;

-- A payer's report only hides their own request. It never confirms the organizer's receipt.
create function paisa_internal.report_paid(p_id uuid)
returns void language plpgsql security definer set search_path = '' as $$
begin
    update paisa_internal.request_parts r set reported = true from auth.users u
        where r.id = p_id and r.payer_id = auth.uid() and u.id = r.payer_id
            and u.email_confirmed_at is not null and lower(btrim(u.email)) = r.payer_email;
    if not found then raise exception 'Request unavailable' using errcode = '42501'; end if;
end;
$$;

create function paisa_internal.finish_request(p_id uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare actor uuid := auth.uid();
begin
    perform pg_advisory_xact_lock(hashtextextended(actor::text, 1));
    update paisa_internal.request_parts r set finished = true
        from paisa_internal.request_plans p
        where r.id = p_id and r.plan_id = p.id and p.owner_id = actor;
    if not found then raise exception 'Request unavailable' using errcode = '42501'; end if;
end;
$$;

create function paisa_internal.cancel_split(p_plan uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare actor uuid := auth.uid();
begin
    if actor is null or p_plan is null then
        raise exception 'Split unavailable' using errcode = '42501';
    end if;
    perform pg_advisory_xact_lock(hashtextextended(actor::text, 1));
    -- A cancellation can arrive before a queued publish. Preserve a tombstone even then.
    if not exists (select from paisa_internal.request_plans where id = p_plan and owner_id = actor)
        and (select count(*) from paisa_internal.request_plans
             where owner_id = actor and created_at > now() - interval '24 hours') >= 1000 then
        raise exception 'Request limit reached' using errcode = 'P0001';
    end if;
    insert into paisa_internal.request_plans as p (id, owner_id, cancelled)
        values (p_plan, actor, true) on conflict (id) do update set cancelled = true
        where p.owner_id = actor;
    if not found then raise exception 'Split unavailable' using errcode = '42501'; end if;
end;
$$;

create function public.paisa_request_split(p_plan uuid, p_receiver text, p_parts jsonb)
returns void language sql security invoker set search_path = '' as $$
    select paisa_internal.request_split(p_plan, p_receiver, p_parts);
$$;
create function public.paisa_my_requests()
returns table(id uuid, "index" integer, paise bigint, receiver text)
language sql security invoker set search_path = '' as $$
    select * from paisa_internal.my_requests();
$$;
create function public.paisa_report_paid(p_id uuid)
returns void language sql security invoker set search_path = '' as $$
    select paisa_internal.report_paid(p_id);
$$;
create function public.paisa_finish_request(p_id uuid)
returns void language sql security invoker set search_path = '' as $$
    select paisa_internal.finish_request(p_id);
$$;
create function public.paisa_cancel_split(p_plan uuid)
returns void language sql security invoker set search_path = '' as $$
    select paisa_internal.cancel_split(p_plan);
$$;

revoke all on function paisa_internal.request_split(uuid,text,jsonb), paisa_internal.my_requests(),
    paisa_internal.report_paid(uuid), public.paisa_report_paid(uuid),
    paisa_internal.finish_request(uuid), paisa_internal.cancel_split(uuid),
    public.paisa_request_split(uuid,text,jsonb), public.paisa_my_requests(),
    public.paisa_finish_request(uuid), public.paisa_cancel_split(uuid)
    from public, anon, authenticated;
grant execute on function paisa_internal.request_split(uuid,text,jsonb), paisa_internal.my_requests(),
    paisa_internal.report_paid(uuid), public.paisa_report_paid(uuid),
    paisa_internal.finish_request(uuid), paisa_internal.cancel_split(uuid),
    public.paisa_request_split(uuid,text,jsonb), public.paisa_my_requests(),
    public.paisa_finish_request(uuid), public.paisa_cancel_split(uuid)
    to authenticated;

commit;
