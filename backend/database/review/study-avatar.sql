-- Atomic mobile equip. No new rights over the catalog, user records or coin ledger.
create or replace function public.study_equip_avatar(p_item uuid, p_confirmed_price integer)
returns jsonb language plpgsql security invoker set search_path='' as $$
declare
  u uuid := auth.uid();
  chosen public.avatar_items%rowtype;
  owned boolean;
  cost integer;
  balance integer;
begin
  if u is null then raise exception 'Sign in required'; end if;
  perform pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended('study-avatar:' || u::text, 0));
  select * into chosen from public.avatar_items where id=p_item;
  if not found or chosen.coin_price is null or chosen.coin_price<0 then raise exception 'Item unavailable'; end if;
  select exists(select 1 from public.student_avatar_inventory where student_id=u and item_id=p_item) into owned;
  cost := case when owned or chosen.is_default then 0 else chosen.coin_price end;
  if cost>0 then
    if p_confirmed_price is distinct from cost then raise exception 'Price changed. Please refresh.'; end if;
    balance := public.purchase_avatar_item(u,p_item,cost);
    if balance is null or balance<0 then raise exception 'Not enough coins'; end if;
    if not exists(select from public.avatar_items where id=p_item and coin_price=cost and not is_default) then
      raise exception 'Price changed. Please refresh.';
    end if;
  end if;
  update public.student_avatar_inventory i set equipped=false
    where i.student_id=u and i.equipped and i.item_id<>p_item
      and exists (select from public.avatar_items a where a.id=i.item_id and a.slot=chosen.slot);
  insert into public.student_avatar_inventory(student_id,item_id,equipped) values(u,p_item,true)
    on conflict(student_id,item_id) do update set equipped=true;
  return jsonb_build_object('equipped',p_item,'charged',cost);
end $$;
revoke all on function public.study_equip_avatar(uuid,integer) from public, anon;
grant execute on function public.study_equip_avatar(uuid,integer) to authenticated;
