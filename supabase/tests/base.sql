-- Copia reducida de la base de datos de producción ANTES de la migración 2.0, para probarla en local.
create role anon; create role authenticated; create role service_role bypassrls;
create schema auth; create schema storage;
create table auth.users (id uuid primary key default gen_random_uuid(), email text, raw_user_meta_data jsonb default '{}');
create function auth.uid() returns uuid language sql stable as $$ select nullif(current_setting('request.uid', true), '')::uuid $$;
grant usage on schema auth, public, storage to anon, authenticated;
create table storage.buckets (id text primary key, name text, public boolean);
create table storage.objects (id uuid primary key default gen_random_uuid(), bucket_id text, name text);
create function storage.foldername(n text) returns text[] language sql immutable as $$ select (string_to_array(n, '/'))[1:array_length(string_to_array(n, '/'), 1) - 1] $$;
alter table storage.objects enable row level security;
grant all on storage.objects to anon, authenticated;
insert into storage.buckets values ('photos', 'photos', true);
create policy "fotos publicas" on storage.objects for select using (bucket_id = 'photos');

create table public.profiles (id uuid primary key references auth.users(id) on delete cascade, username text unique not null check (char_length(username) between 3 and 30), bio text default '', created_at timestamptz default now());
create table public.trails (
  id uuid primary key default gen_random_uuid(), user_id uuid references public.profiles(id) on delete cascade, name text not null check (char_length(name) between 1 and 120),
  description text default '', activity text not null default 'hiking', difficulty int not null default 2 check (difficulty between 1 and 5),
  distance_m double precision not null default 0, elev_gain_m double precision not null default 0, elev_loss_m double precision not null default 0, max_ele_m double precision not null default 0, min_ele_m double precision not null default 0,
  moving_time_s bigint not null default 0, total_time_s bigint not null default 0, circular boolean not null default false, start_lat double precision not null default 0, start_lon double precision not null default 0,
  is_public boolean not null default true, cover_url text, points jsonb not null default '[]', waypoints jsonb not null default '[]', created_at timestamptz default now(),
  source text not null default 'user', trail_type text, ref text, province text, town text, operator text, source_url text, attribution text, external_id text unique, needs_elevation boolean not null default false,
  updated_at timestamptz default now(), community text, cover_attribution text, cover_page text, photo_checked boolean not null default false, photo_kind text, cover_source text);
create table public.comments (id uuid primary key default gen_random_uuid(), trail_id uuid not null references public.trails(id) on delete cascade, user_id uuid not null references public.profiles(id) on delete cascade, text text not null check (char_length(text) between 1 and 1000), created_at timestamptz default now());
create table public.claps (trail_id uuid references public.trails(id) on delete cascade, user_id uuid references public.profiles(id) on delete cascade, created_at timestamptz default now(), primary key (trail_id, user_id));
create table public.follows (follower_id uuid references public.profiles(id) on delete cascade, followee_id uuid references public.profiles(id) on delete cascade, created_at timestamptz default now(), primary key (follower_id, followee_id), check (follower_id <> followee_id));
create table public.places (id bigint primary key, name text not null, lat double precision not null, lon double precision not null, province text not null, kind text, community text);
create table public.app_secrets (name text primary key, value text not null);
alter table public.profiles enable row level security; alter table public.trails enable row level security; alter table public.comments enable row level security;
alter table public.claps enable row level security; alter table public.follows enable row level security; alter table public.places enable row level security; alter table public.app_secrets enable row level security;

create function public.handle_new_user() returns trigger language plpgsql security definer set search_path = public as $$
begin insert into public.profiles (id, username) values (new.id, split_part(new.email, '@', 1)); return new; end $$;
create trigger on_auth_user_created after insert on auth.users for each row execute function public.handle_new_user();

create policy "perfiles visibles" on public.profiles for select using (true);
create policy "editar mi perfil" on public.profiles for update using (auth.uid() = id) with check (auth.uid() = id);
create policy "rutas publicas o mias" on public.trails for select using (is_public or auth.uid() = user_id);
create policy "subir mis rutas" on public.trails for insert with check (auth.uid() = user_id);
create policy "editar mis rutas" on public.trails for update using (auth.uid() = user_id);
create policy "borrar mis rutas" on public.trails for delete using (auth.uid() = user_id);
create policy "comentarios visibles" on public.comments for select using (true);
create policy "comentar" on public.comments for insert with check (auth.uid() = user_id);
create policy "borrar mis comentarios" on public.comments for delete using (auth.uid() = user_id);
create policy "aplausos visibles" on public.claps for select using (true);
create policy "aplaudir" on public.claps for insert with check (auth.uid() = user_id);
create policy "quitar aplauso" on public.claps for delete using (auth.uid() = user_id);
create policy "seguidores visibles" on public.follows for select using (true);
create policy "seguir" on public.follows for insert with check (auth.uid() = follower_id);
create policy "dejar de seguir" on public.follows for delete using (auth.uid() = follower_id);
create policy "lugares visibles" on public.places for select using (true);

create view public.trail_feed with (security_invoker = on) as
select t.id, t.user_id, coalesce(p.username, case t.source when 'fedme' then 'Senderos homologados FEDME'::text else 'Maprog'::text end) as username, t.name, t.description, t.activity, t.difficulty,
  t.distance_m, t.elev_gain_m, t.elev_loss_m, t.max_ele_m, t.min_ele_m, t.moving_time_s, t.total_time_s, t.circular, t.start_lat, t.start_lon, t.cover_url,
  (select count(*) from jsonb_array_elements(t.waypoints) w where w->>'photo' is not null)::int as photo_count, jsonb_array_length(t.waypoints) as waypoint_count,
  (select count(*) from public.claps c where c.trail_id = t.id)::int as claps_count, (select count(*) from public.comments m where m.trail_id = t.id)::int as comments_count,
  (least(100::bigint, 10 + case when char_length(t.description) > 300 then 12 when char_length(t.description) > 80 then 8 when char_length(t.description) > 0 then 3 else 0 end
   + least((select count(*) from jsonb_array_elements(t.waypoints) w where w->>'photo' is not null), 5) * 3 + least(jsonb_array_length(t.waypoints), 5) * 2
   + least((select count(*) from public.claps c where c.trail_id = t.id) * 3, 30) + least((select count(*) from public.comments m where m.trail_id = t.id) * 4, 20)
   + case when t.source <> 'user' then 20 else 0 end))::int as trail_rank,
  t.created_at, t.source, t.trail_type, t.ref, t.province, t.town, t.operator, t.source_url, t.attribution, t.community, t.cover_attribution, t.cover_page
from public.trails t left join public.profiles p on p.id = t.user_id where t.is_public or t.user_id = auth.uid();
create view public.comment_feed with (security_invoker = on) as select c.id, c.trail_id, c.user_id, p.username, c.text, c.created_at from public.comments c join public.profiles p on p.id = c.user_id;
create function public.trail_kind(public.trail_feed) returns text language sql stable as $$ select case when $1.source = 'user' then 'USUARIO' else coalesce($1.trail_type, 'OTRO') end $$;
grant all on all tables in schema public to anon, authenticated;
