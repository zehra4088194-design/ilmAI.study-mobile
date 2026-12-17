-- Optional review script. Run only on a disposable or explicitly approved project.
-- No balance, plan, subscription, or user grant is modified.
begin;
create table if not exists public.study_paper_receipts (
 transaction_id text primary key,
 user_id uuid not null references auth.users(id) on delete cascade,
 created_at timestamptz not null default now(),
 claim uuid,
 used_at timestamptz
);
alter table public.study_paper_receipts enable row level security;
revoke all on public.study_paper_receipts from public,anon,authenticated;
grant select,insert,update,delete on public.study_paper_receipts to service_role;
create index if not exists study_rewards_available on public.study_paper_receipts(user_id,created_at)
 where used_at is null and claim is null;

create or replace function public.study_reserve_paper_rewards(p_user uuid)
returns uuid language plpgsql security invoker set search_path='' as $$
declare chosen text[]; ticket uuid:=gen_random_uuid();
begin
 select array_agg(transaction_id) into chosen from (
   select transaction_id from public.study_paper_receipts
   where user_id=p_user and claim is null and used_at is null and created_at>now()-interval '20 minutes'
   order by created_at,transaction_id limit 2 for update skip locked
 ) eligible;
 if coalesce(cardinality(chosen),0)<>2 then return null;end if;
 update public.study_paper_receipts set claim=ticket where user_id=p_user and transaction_id=any(chosen);
 return ticket;
end $$;
create or replace function public.study_finish_paper_rewards(p_user uuid,p_claim uuid,p_used boolean)
returns void language sql security invoker set search_path='' as $$
 update public.study_paper_receipts
 set used_at=case when p_used then now() end, claim=case when p_used then p_claim end
 where user_id=p_user and claim=p_claim and used_at is null;
$$;
revoke execute on function public.study_reserve_paper_rewards(uuid) from public,anon,authenticated;
revoke execute on function public.study_finish_paper_rewards(uuid,uuid,boolean) from public,anon,authenticated;
grant execute on function public.study_reserve_paper_rewards(uuid) to service_role;
grant execute on function public.study_finish_paper_rewards(uuid,uuid,boolean) to service_role;
commit;
