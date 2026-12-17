-- Disposable CI database only
create role anon;
create role authenticated;
create role service_role bypassrls;
create schema auth;
create table auth.users(id uuid primary key);
insert into auth.users values('10000000-1111-4111-8111-111111111111'),('20000000-1111-4111-8111-111111111111');
