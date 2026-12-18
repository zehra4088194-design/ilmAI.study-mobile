-- Disposable PostgreSQL fixture only. Run after rewards-check.sql.
reset role;
create function auth.uid() returns uuid language sql as $$select '10000000-1111-4111-8111-111111111111'::uuid$$;
grant usage on schema auth to authenticated;
create table public.avatar_items(id uuid primary key, slot text, coin_price integer, is_default boolean);
create table public.student_avatar_inventory(student_id uuid, item_id uuid, equipped boolean, unique(student_id,item_id));
create table public.test_balance(coins int);
insert into public.test_balance values (100);
insert into public.avatar_items values
 ('10000000-1111-4111-8111-111111111110','background',0,true),
 ('10000000-1111-4111-8111-111111111111','background',80,false),
 ('10000000-1111-4111-8111-111111111112','accessory',120,false);
grant select on public.avatar_items to authenticated;
grant select,insert,update on public.student_avatar_inventory,public.test_balance to authenticated;
create function public.purchase_avatar_item(u uuid, item uuid, cost integer) returns integer language sql as $$
 update public.test_balance set coins=coins-cost where coins>=cost returning coins
$$;
