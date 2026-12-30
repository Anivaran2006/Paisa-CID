-- Run in a disposable migrated database with two test accounts. Reverts every write.
begin;
do $$
declare
    ids uuid[] := array(select id from auth.users order by id limit 2);
begin
    if cardinality(ids) < 2 then raise exception 'Create two test users first'; end if;
    perform set_config('paisa.test_a', ids[1]::text, true);
    perform set_config('paisa.test_b', ids[2]::text, true);
end;
$$;

set local role anon;
do $$
begin
    begin
        perform * from public.paisa_ledger;
        raise exception 'Anonymous read unexpectedly succeeded';
    exception when insufficient_privilege then null; end;
    begin
        perform * from public.paisa_apply('{}');
        raise exception 'Anonymous RPC unexpectedly succeeded';
    exception when insufficient_privilege then null; end;
end;
$$;

set local role authenticated;
do $$
declare
    a uuid := current_setting('paisa.test_a')::uuid;
    b uuid := current_setting('paisa.test_b')::uuid;
    k text := gen_random_uuid()::text;
    tx jsonb := jsonb_build_object(
        'record_key', k, 'mutation', gen_random_uuid(), 'revision', 0, 'deleted', false,
        'kind', 'EXPENSE', 'entry_date', '2026-11-30', 'amount_paise', 101,
        'category', 'FOOD', 'payment', 'UPI', 'source', '', 'note', '  Chai  '
    );
    original public.paisa_ledger%rowtype;
    changed public.paisa_ledger%rowtype;
    result public.paisa_ledger%rowtype;
begin
    perform set_config('request.jwt.claim.sub', a::text, true);
    perform set_config('request.jwt.claims', jsonb_build_object('sub', a)::text, true);
    select * into strict original from public.paisa_apply(tx);
    if original.user_id <> a or original.amount_paise <> 101 or original.note <> '  Chai  ' then
        raise exception 'Insert mismatch';
    end if;
    select * into strict result from public.paisa_ledger where record_key = k;
    if result is distinct from original then raise exception 'Owner read failed'; end if;
    select * into strict result from public.paisa_apply(tx);
    if result is distinct from original then raise exception 'Retry changed the row'; end if;

    begin
        perform * from public.paisa_apply(tx || jsonb_build_object('user_id', b));
        raise exception 'Owner spoof unexpectedly succeeded';
    exception when insufficient_privilege then null; end;
    begin
        perform * from public.paisa_apply(tx || jsonb_build_object(
            'record_key', gen_random_uuid(), 'mutation', gen_random_uuid(), 'amount_paise', -1));
        raise exception 'Negative amount accepted';
    exception when check_violation then null; end;
    begin
        perform * from public.paisa_apply((tx - 'payment') || jsonb_build_object(
            'record_key', gen_random_uuid(), 'mutation', gen_random_uuid()));
        raise exception 'Missing payment accepted';
    exception when check_violation then null; end;
    begin
        update public.paisa_ledger set revision = 0 where record_key = k;
        raise exception 'Direct update unexpectedly succeeded';
    exception when insufficient_privilege then null; end;
    begin
        delete from public.paisa_ledger where record_key = k;
        raise exception 'Direct delete unexpectedly succeeded';
    exception when insufficient_privilege then null; end;

    select * into strict changed from public.paisa_apply(tx || jsonb_build_object(
        'revision', original.revision, 'mutation', gen_random_uuid(), 'amount_paise', 99999999999));
    if changed.revision <= original.revision or changed.amount_paise <> 99999999999 then
        raise exception 'Edit failed';
    end if;
    select * into strict result from public.paisa_apply(tx || jsonb_build_object(
        'revision', original.revision, 'mutation', gen_random_uuid()));
    if result is distinct from changed then raise exception 'Stale edit overwrote winner'; end if;

    select * into strict result from public.paisa_apply((tx - 'payment' - 'category') ||
        jsonb_build_object('record_key', gen_random_uuid(), 'mutation', gen_random_uuid(),
                           'kind', 'INCOME', 'source', 'Salary'));
    if result.revision <= changed.revision then raise exception 'Income not ordered'; end if;
    select * into strict result from public.paisa_apply(jsonb_build_object(
        'record_key', '9899-01', 'mutation', gen_random_uuid(), 'revision', 0,
        'deleted', false, 'amount_paise', 30000));
    if result.amount_paise <> 30000 then raise exception 'Budget mismatch'; end if;

    select * into strict changed from public.paisa_apply(jsonb_build_object(
        'record_key', k, 'mutation', gen_random_uuid(), 'revision', changed.revision, 'deleted', true));
    if not changed.deleted or changed.amount_paise is not null or changed.note is not null then
        raise exception 'Tombstone retained payload';
    end if;
    select * into strict result from public.paisa_apply(tx);
    if result is distinct from changed then raise exception 'Retry resurrected deletion'; end if;

    perform set_config('request.jwt.claim.sub', b::text, true);
    perform set_config('request.jwt.claims', jsonb_build_object('sub', b)::text, true);
    if exists (select from public.paisa_ledger where user_id = a) then
        raise exception 'Cross-owner read succeeded';
    end if;
    select * into strict result from public.paisa_apply(tx);
    if result.user_id <> b or result.deleted then raise exception 'Owner keys collided'; end if;
    select * into strict result from public.paisa_ledger where record_key = k;
    if result.user_id <> b then raise exception 'Wrong owner returned'; end if;
end;
$$;
rollback;
