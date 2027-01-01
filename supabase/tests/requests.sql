-- Run as the SQL administrator after both migrations in a disposable project only.
-- Synthetic auth identities, requests and changes to verification all roll back.
begin;
do $$
declare
    label text;
    user_id uuid;
begin
    foreach label in array array['organizer','asha','zoe','pending','other'] loop
        user_id := gen_random_uuid();
        perform set_config('paisa.' || label, user_id::text, true);
        insert into auth.users (id, email, email_confirmed_at)
            values (user_id, user_id::text || '@example.invalid',
                    case when label <> 'pending' then now() end);
    end loop;
end;
$$;

set local role anon;
do $$
begin
    begin
        perform * from public.paisa_my_requests();
        raise exception 'Anonymous inbox unexpectedly allowed';
    exception when insufficient_privilege then null; end;
    begin
        perform public.paisa_request_split(gen_random_uuid(), 'test@bank', '[]');
        raise exception 'Anonymous publish unexpectedly allowed';
    exception when insufficient_privilege then null; end;
end;
$$;

set local role authenticated;
do $$
declare
    organizer text := current_setting('paisa.organizer');
    asha text := current_setting('paisa.asha');
    zoe text := current_setting('paisa.zoe');
    pending text := current_setting('paisa.pending');
    plan uuid := gen_random_uuid();
    addr text := 'test.user-1@bank';
    a uuid := gen_random_uuid();
    b uuid := gen_random_uuid();
    c uuid := gen_random_uuid();
    one jsonb := jsonb_build_object('id', a, 'index', 1, 'paise', 3334, 'email', upper(asha) || '@example.invalid');
    two jsonb := jsonb_build_object('id', b, 'index', 2, 'paise', 3333, 'email', zoe || '@example.invalid');
    three jsonb := jsonb_build_object('id', c, 'index', 3, 'paise', 3333, 'email', pending || '@example.invalid');
    inbox record;
    bad jsonb;
    early uuid := gen_random_uuid();
begin
    perform set_config('paisa.plan', plan::text, true);
    perform set_config('paisa.reported', a::text, true);
    perform set_config('request.jwt.claim.sub', organizer, true);
    begin
        perform * from paisa_internal.request_parts;
        raise exception 'Client can read addresses directly';
    exception when insufficient_privilege then null; end;
    begin
        update paisa_internal.request_plans set cancelled = true;
        raise exception 'Client can write directly';
    exception when insufficient_privilege then null; end;

    perform public.paisa_request_split(plan, addr, jsonb_build_array(one));
    foreach bad in array array[
        one || '{"paise":3333}'::jsonb,
        two || '{"paise":-2}'::jsonb,
        two || '{"paise":100}'::jsonb,
        two || '{"reported":true}'::jsonb,
        two || '{"index":1}'::jsonb,
        two || jsonb_build_object('email', asha || '@example.invalid'),
        two || jsonb_build_object('email', organizer || '@example.invalid')
    ] loop
        begin
            perform public.paisa_request_split(plan, addr, jsonb_build_array(bad));
            raise exception 'Invalid assignment accepted';
        exception when invalid_parameter_value or check_violation then null; end;
    end loop;
    begin
        perform public.paisa_request_split(plan, addr, jsonb_build_array(two, two));
        raise exception 'Duplicate request accepted';
    exception when invalid_parameter_value then null; end;
    begin
        perform public.paisa_request_split(plan, 'another@bank', jsonb_build_array(two));
        raise exception 'Receiver was mutable';
    exception when insufficient_privilege then null; end;
    begin
        perform public.paisa_request_split(plan, addr, jsonb_build_array(two, three || '{"paise":0}'));
        raise exception 'Partial batch accepted';
    exception when check_violation then null; end;
    perform set_config('request.jwt.claim.sub', zoe, true);
    if exists (select from public.paisa_my_requests()) then raise exception 'Partial write escaped'; end if;

    perform set_config('request.jwt.claim.sub', organizer, true);
    perform public.paisa_request_split(plan, addr, jsonb_build_array(two, three));
    perform public.paisa_request_split(plan, addr, jsonb_build_array(one, two, three));
    if exists (select from public.paisa_my_requests()) then raise exception 'Owner saw payer inbox'; end if;
    perform public.paisa_cancel_split(early);
    begin
        perform public.paisa_request_split(early, addr, jsonb_build_array(one));
        raise exception 'Delayed publish escaped cancellation';
    exception when insufficient_privilege then null; end;

    perform set_config('request.jwt.claim.sub', current_setting('paisa.other'), true);
    -- An email claim supplied by the caller must never substitute for the verified user row.
    perform set_config('request.jwt.claims', jsonb_build_object('sub', current_setting('paisa.other'),
        'email', asha || '@example.invalid')::text, true);
    if exists (select from public.paisa_my_requests()) then raise exception 'Other payer saw a request'; end if;
    perform set_config('request.jwt.claim.sub', pending, true);
    if exists (select from public.paisa_my_requests()) then raise exception 'Unverified email saw a request'; end if;
    begin
        perform public.paisa_request_split(gen_random_uuid(), addr, jsonb_build_array(one));
        raise exception 'Unverified publisher accepted';
    exception when insufficient_privilege then null; end;

    perform set_config('request.jwt.claim.sub', asha, true);
    select * into strict inbox from public.paisa_my_requests();
    if to_jsonb(inbox) <> jsonb_build_object('id',a,'index',1,'paise',3334,'receiver',addr) then
        raise exception 'Wrong share or private fields leaked';
    end if;
    begin
        perform public.paisa_cancel_split(plan);
        raise exception 'Payer cancelled the entire plan';
    exception when insufficient_privilege then null; end;
    begin
        perform public.paisa_finish_request(a);
        raise exception 'Payer confirmed receipt for owner';
    exception when insufficient_privilege then null; end;
    begin
        perform public.paisa_report_paid(b);
        raise exception 'Payer marked another share paid';
    exception when insufficient_privilege then null; end;
    perform public.paisa_report_paid(a);
    perform public.paisa_report_paid(a);
    if exists (select from public.paisa_my_requests()) then raise exception 'Replayed payer action'; end if;

    perform set_config('request.jwt.claim.sub', zoe, true);
    select * into strict inbox from public.paisa_my_requests();
    if inbox.id <> b or inbox."index" <> 2 or inbox.paise <> 3333 then raise exception 'Wrong payer'; end if;
    perform set_config('request.jwt.claim.sub', organizer, true);
    perform public.paisa_finish_request(b);
    perform public.paisa_finish_request(b);
    perform public.paisa_request_split(plan, addr, jsonb_build_array(one, two, three));
    perform set_config('request.jwt.claim.sub', zoe, true);
    if exists (select from public.paisa_my_requests()) then raise exception 'Closed request reopened'; end if;
end;
$$;
reset role;
do $$
begin
    if not exists (select from paisa_internal.request_parts where id = current_setting('paisa.reported')::uuid
        and reported and not finished) then raise exception 'Self report became bank confirmation'; end if;
end;
$$;
update auth.users set email_confirmed_at = now() where id = current_setting('paisa.pending')::uuid;
set local role authenticated;
do $$
declare
    plan uuid := current_setting('paisa.plan')::uuid;
begin
    perform set_config('request.jwt.claim.sub', current_setting('paisa.pending'), true);
    if (select count(*) from public.paisa_my_requests()) <> 1 then raise exception 'Late verification failed'; end if;
    perform set_config('request.jwt.claim.sub', current_setting('paisa.organizer'), true);
    perform public.paisa_cancel_split(plan);
    perform public.paisa_cancel_split(plan);
    perform set_config('request.jwt.claim.sub', current_setting('paisa.pending'), true);
    if exists (select from public.paisa_my_requests()) then raise exception 'Cancelled request still visible'; end if;
end;
$$;
rollback;
