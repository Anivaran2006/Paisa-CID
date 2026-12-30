-- A single per-owner revision stream covers expenses, income, budgets and tombstones.
begin;

create table public.paisa_ledger (
    user_id uuid not null references auth.users(id) on delete cascade,
    record_key text not null,
    revision bigint not null check (revision > 0),
    mutation uuid not null,
    deleted boolean not null,
    amount_paise bigint,
    kind text,
    entry_date date,
    category text,
    payment text,
    source text,
    note text,
    primary key (user_id, record_key),
    unique (user_id, revision),
    unique (user_id, mutation),
    constraint valid_key check (
        record_key ~ '^[a-f0-9]{8}-([a-f0-9]{4}-){3}[a-f0-9]{12}$' or
        record_key ~ '^(19[0-9]{2}|[2-9][0-9]{3})-(0[1-9]|1[0-2])$'
    ),
    -- IS TRUE is intentional. A SQL NULL must never satisfy a required field.
    constraint valid_record check ((
        case
            when deleted then
                amount_paise is null and kind is null and entry_date is null and
                category is null and payment is null and source is null and note is null
            when length(record_key) = 7 then
                amount_paise between 1 and 99999999999 and kind is null and
                entry_date is null and category is null and payment is null and
                source is null and note is null
            else
                amount_paise between 1 and 99999999999 and
                entry_date between date '1900-01-01' and date '9999-12-31' and
                length(note) <= 500 and (
                    (kind = 'EXPENSE' and source = '' and
                        category in ('FOOD', 'TRAVEL', 'SHOPPING', 'EDUCATION',
                                     'ENTERTAINMENT', 'BILLS', 'HEALTH', 'OTHER') and
                        payment in ('CASH', 'UPI', 'BANK', 'CARD')) or
                    (kind = 'INCOME' and category is null and payment is null and
                        length(source) <= 80 and source ~ '[^[:space:]]')
                )
        end
    ) is true)
);

alter table public.paisa_ledger enable row level security;
revoke all on public.paisa_ledger from public, anon, authenticated;
grant select on public.paisa_ledger to authenticated;
create policy paisa_owner_read on public.paisa_ledger for select to authenticated
    using ((select auth.uid()) = user_id);

-- No client write grants or write policies. Only the checked RPC may advance a revision.
-- Keep the privileged helper outside the API's exposed schemas.
create schema paisa_internal;
revoke all on schema paisa_internal from public, anon, authenticated;
grant usage on schema paisa_internal to authenticated;

create function paisa_internal.apply_change(p_change jsonb)
returns setof public.paisa_ledger
language plpgsql volatile security definer set search_path = ''
as $$
declare
    v_owner uuid := auth.uid();
    v_key text := p_change ->> 'record_key';
    v_base bigint := (p_change ->> 'revision')::bigint;
    v_mutation uuid := (p_change ->> 'mutation')::uuid;
    v_current public.paisa_ledger%rowtype;
    v_next bigint;
begin
    if v_owner is null or p_change ? 'user_id' then
        raise exception 'Only the signed-in owner may write' using errcode = '42501';
    end if;
    if v_base is null or v_base < 0 or v_mutation is null or v_key is null then
        raise exception 'Invalid change' using errcode = '22023';
    end if;

    -- Unlike nextval() alone, this prevents a later revision becoming visible first.
    -- Every write for the same owner holds this transaction lock until commit.
    perform pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(v_owner::text, 0));
    select * into v_current from public.paisa_ledger
        where user_id = v_owner and record_key = v_key;
    if found then
        if v_current.mutation = v_mutation or v_current.revision <> v_base then
            return next v_current;
            return;
        end if;
    elsif v_base <> 0 then
        raise exception 'Unknown base revision' using errcode = '22023';
    end if;

    select coalesce(max(revision), 0) + 1 into v_next
        from public.paisa_ledger where user_id = v_owner;

    return query
        insert into public.paisa_ledger (
            user_id, record_key, revision, mutation, deleted, amount_paise,
            kind, entry_date, category, payment, source, note
        ) values (
            v_owner, v_key, v_next, v_mutation, (p_change ->> 'deleted')::boolean,
            (p_change ->> 'amount_paise')::bigint, p_change ->> 'kind',
            (p_change ->> 'entry_date')::date, p_change ->> 'category',
            p_change ->> 'payment', p_change ->> 'source', p_change ->> 'note'
        )
        on conflict (user_id, record_key) do update set
            revision = excluded.revision,
            mutation = excluded.mutation,
            deleted = excluded.deleted,
            amount_paise = excluded.amount_paise,
            kind = excluded.kind,
            entry_date = excluded.entry_date,
            category = excluded.category,
            payment = excluded.payment,
            source = excluded.source,
            note = excluded.note
        returning *;
end;
$$;
revoke all on function paisa_internal.apply_change(jsonb) from public, anon, authenticated;
grant execute on function paisa_internal.apply_change(jsonb) to authenticated;

create function public.paisa_apply(p_change jsonb)
returns setof public.paisa_ledger
language sql volatile security invoker set search_path = ''
as $$
    select * from paisa_internal.apply_change(p_change);
$$;
revoke all on function public.paisa_apply(jsonb) from public, anon, authenticated;
grant execute on function public.paisa_apply(jsonb) to authenticated;

commit;
