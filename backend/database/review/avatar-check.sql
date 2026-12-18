-- Disposable CI only
set role authenticated;
do $$
declare a uuid:='10000000-1111-4111-8111-111111111110'; b uuid:='10000000-1111-4111-8111-111111111111';
 c uuid:='10000000-1111-4111-8111-111111111112';
begin
 if has_function_privilege('anon','public.study_equip_avatar(uuid,integer)','execute') then raise exception 'anonymous grant'; end if;
 perform public.study_equip_avatar(a,0);
 begin
   perform public.study_equip_avatar(b,1);
   raise exception 'incorrect price accepted' using errcode='23514';
 exception when raise_exception then if sqlerrm not like 'Price changed%' then raise; end if; end;
 perform public.study_equip_avatar(b,80);
 perform public.study_equip_avatar(b,80);
 if (select coins from public.test_balance)<>20 then raise exception 'duplicate charge'; end if;
 if (select count(*) from public.student_avatar_inventory where equipped)<>1 then raise exception 'two items in slot';end if;
 begin
   perform public.study_equip_avatar(c,120);
   raise exception 'negative balance allowed' using errcode='23514';
 exception when raise_exception then if sqlerrm<>'Not enough coins' then raise; end if; end;
 if exists(select from public.student_avatar_inventory where item_id=c) then raise exception 'unpaid';end if;
end $$;
reset role;
