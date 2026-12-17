-- Disposable CI database only
set role service_role;
do $$
declare u uuid:='10000000-1111-4111-8111-111111111111';
        v uuid:='20000000-1111-4111-8111-111111111111';
        t uuid;
begin
 if has_function_privilege('authenticated','public.study_reserve_paper_rewards(uuid)','execute') then raise exception 'client role must not reserve';end if;
 if has_table_privilege('anon','public.study_paper_receipts','INSERT') then raise exception 'client inserts not allowed';end if;
 insert into public.study_paper_receipts(transaction_id,user_id) values('a',u),('b',v);
 insert into public.study_paper_receipts(transaction_id,user_id) values('a',u) on conflict do nothing;
 insert into public.study_paper_receipts(transaction_id,user_id,created_at) values('stale',u,now()-interval '45 minutes');
 if public.study_reserve_paper_rewards(u) is not null then raise exception 'single, stale, replayed or cross-account receipts accepted';end if;
 insert into public.study_paper_receipts(transaction_id,user_id) values('c',u);
 t:=public.study_reserve_paper_rewards(u);
 if t is null then raise exception 'eligible claim rejected';end if;
 perform public.study_finish_paper_rewards(v,t,false);
 if public.study_reserve_paper_rewards(u) is not null then raise exception 'wrong owner or reused claim';end if;
 perform public.study_finish_paper_rewards(u,t,false);
 t:=public.study_reserve_paper_rewards(u);
 if t is null then raise exception 'failed export lost rewards';end if;
 perform public.study_finish_paper_rewards(u,t,true);
 perform public.study_finish_paper_rewards(u,t,false);
 if public.study_reserve_paper_rewards(u) is not null then raise exception 'used receipts released';end if;
end $$;
