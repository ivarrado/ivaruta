-- =====================================================================
-- Ivaruta 2.0: seguridad, moderación, borrado de cuenta, tiempo, valoraciones y seguimiento en directo
-- Se puede ejecutar más de una vez sin problema. No borra ni cambia ninguna ruta.
-- =====================================================================

-- ---------- 1. Perfiles ----------
-- Antes, si no se elegía nombre, el usuario público era la primera parte del correo: se publicaba un dato privado.
create or replace function public.handle_new_user()
returns trigger language plpgsql security definer set search_path = public as $$
declare base text; candidate text; n int := 0;
begin
  base := left(regexp_replace(lower(coalesce(new.raw_user_meta_data->>'username', '')), '[^a-z0-9_.]', '', 'g'), 24);
  if char_length(base) < 3 then base := 'senderista' || (1000 + floor(random() * 9000))::int; end if;
  candidate := base;
  while exists (select 1 from public.profiles where username = candidate) loop
    n := n + 1; candidate := base || n::text;
  end loop;
  insert into public.profiles (id, username) values (new.id, candidate);
  return new;
end $$;
revoke execute on function public.handle_new_user() from public, anon, authenticated;

alter table public.profiles drop constraint if exists profiles_username_formato;
alter table public.profiles add constraint profiles_username_formato check (username ~ '^[a-z0-9_.]{3,30}$') not valid;
alter table public.profiles drop constraint if exists profiles_bio_largo;
alter table public.profiles add constraint profiles_bio_largo check (char_length(coalesce(bio, '')) <= 500) not valid;

-- ---------- 2. Bloqueos y denuncias ----------
create table if not exists public.blocks (
  blocker_id uuid not null references public.profiles(id) on delete cascade,
  blocked_id uuid not null references public.profiles(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (blocker_id, blocked_id),
  check (blocker_id <> blocked_id)
);
create index if not exists blocks_blocked_idx on public.blocks (blocked_id);

create table if not exists public.reports (
  id uuid primary key default gen_random_uuid(),
  reporter_id uuid references public.profiles(id) on delete set null,
  kind text not null check (kind in ('trail', 'comment', 'profile')),
  target_id text not null check (char_length(target_id) <= 60),
  reason text not null check (char_length(reason) between 1 and 500),
  created_at timestamptz not null default now(),
  reviewed_at timestamptz
);
create index if not exists reports_pendientes_idx on public.reports (created_at) where reviewed_at is null;
create index if not exists reports_reporter_idx on public.reports (reporter_id);

alter table public.blocks enable row level security;
alter table public.reports enable row level security;

-- ---------- 3. Previsión del tiempo guardada (solo la usa la función «tiempo») ----------
create table if not exists public.weather_cache (
  place text primary key,          -- «37.05,-3.31»
  data jsonb not null,
  expires_at timestamptz not null,
  last_modified text
);
alter table public.weather_cache enable row level security;

-- ---------- 4. Funciones para las reglas ----------
-- ¿Todas las fotos de los puntos están en nuestro almacén? Evita enlazar imágenes de otros sitios.
create or replace function public.fotos_propias(waypoints jsonb, cover text)
returns boolean language sql immutable set search_path = pg_catalog, pg_temp as $$
  select coalesce(cover, '') ~ '^$|^https://[a-z0-9]+\.supabase\.co/storage/v1/object/public/photos/'
     and not exists (
       select 1 from jsonb_array_elements(waypoints) w
       where coalesce(w->>'photo', '') !~ '^$|^https://[a-z0-9]+\.supabase\.co/storage/v1/object/public/photos/')
$$;

-- No se puede comentar en la ruta de alguien que te ha bloqueado. Se mira con permisos propios porque nadie puede ver
-- los bloqueos de otra persona.
create or replace function public.puede_comentar(ruta uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select exists (
    select 1 from public.trails t
    where t.id = ruta and (t.is_public or t.user_id = auth.uid())
      and not exists (select 1 from public.blocks b where b.blocker_id = t.user_id and b.blocked_id = auth.uid()))
$$;
revoke execute on function public.puede_comentar(uuid) from public, anon;
grant execute on function public.puede_comentar(uuid) to authenticated;

-- ---------- 5. Reglas de acceso ----------
-- (select auth.uid()) se calcula una vez por consulta y no una vez por fila.
drop policy if exists "editar mi perfil" on public.profiles;
create policy "editar mi perfil" on public.profiles for update to authenticated
  using ((select auth.uid()) = id) with check ((select auth.uid()) = id);

drop policy if exists "rutas publicas o mias" on public.trails;
create policy "rutas publicas o mias" on public.trails for select using (is_public or (select auth.uid()) = user_id);

-- Un usuario no puede hacer pasar su ruta por un sendero homologado ni enlazar fotos de fuera.
drop policy if exists "subir mis rutas" on public.trails;
create policy "subir mis rutas" on public.trails for insert to authenticated with check (
  (select auth.uid()) = user_id and source = 'user' and external_id is null and trail_type is null and ref is null
  and operator is null and source_url is null and attribution is null and cover_page is null and cover_attribution is null
  and not needs_elevation and public.fotos_propias(waypoints, cover_url));
drop policy if exists "editar mis rutas" on public.trails;
create policy "editar mis rutas" on public.trails for update to authenticated
  using ((select auth.uid()) = user_id and source = 'user')
  with check (
    (select auth.uid()) = user_id and source = 'user' and external_id is null and trail_type is null and ref is null
    and operator is null and source_url is null and attribution is null and cover_page is null and cover_attribution is null
    and not needs_elevation and public.fotos_propias(waypoints, cover_url));
drop policy if exists "borrar mis rutas" on public.trails;
create policy "borrar mis rutas" on public.trails for delete to authenticated using ((select auth.uid()) = user_id);

drop policy if exists "comentarios visibles" on public.comments;
create policy "comentarios visibles" on public.comments for select using (exists (select 1 from public.trails t where t.id = trail_id));
drop policy if exists "comentar" on public.comments;
create policy "comentar" on public.comments for insert to authenticated with check ((select auth.uid()) = user_id and public.puede_comentar(trail_id));
-- Quien publica una ruta también puede quitar comentarios de ella
drop policy if exists "borrar mis comentarios" on public.comments;
create policy "borrar mis comentarios" on public.comments for delete to authenticated using (
  (select auth.uid()) = user_id or exists (select 1 from public.trails t where t.id = trail_id and t.user_id = (select auth.uid())));

drop policy if exists "aplaudir" on public.claps;
create policy "aplaudir" on public.claps for insert to authenticated with check ((select auth.uid()) = user_id);
drop policy if exists "quitar aplauso" on public.claps;
create policy "quitar aplauso" on public.claps for delete to authenticated using ((select auth.uid()) = user_id);
drop policy if exists "seguir" on public.follows;
create policy "seguir" on public.follows for insert to authenticated with check ((select auth.uid()) = follower_id);
drop policy if exists "dejar de seguir" on public.follows;
create policy "dejar de seguir" on public.follows for delete to authenticated using ((select auth.uid()) = follower_id);

drop policy if exists "mis bloqueos" on public.blocks;
create policy "mis bloqueos" on public.blocks for all to authenticated
  using ((select auth.uid()) = blocker_id) with check ((select auth.uid()) = blocker_id);
drop policy if exists "denunciar" on public.reports;
create policy "denunciar" on public.reports for insert to authenticated
  with check ((select auth.uid()) = reporter_id and reviewed_at is null);

-- Permisos mínimos: sin cuenta solo se lee; con cuenta, solo lo que usa la app.
do $$ declare t text; begin
  foreach t in array array['profiles','trails','comments','claps','follows','places','blocks','reports','weather_cache',
                           'app_secrets','fedme_queue','import_provinces','trail_import_queue','trail_feed','comment_feed'] loop
    if to_regclass('public.' || t) is not null then
      execute format('revoke all on public.%I from anon, authenticated', t);
    end if;
  end loop;
end $$;
grant select on public.profiles, public.trails, public.comments, public.claps, public.follows, public.places, public.trail_feed, public.comment_feed to anon, authenticated;
grant insert, delete on public.trails, public.comments, public.claps, public.follows, public.blocks to authenticated;
grant select on public.blocks to authenticated;
grant update on public.trails to authenticated;
grant update (bio, username) on public.profiles to authenticated;
grant insert on public.reports to authenticated;

-- ---------- 6. Límites de tamaño y de cantidad ----------
alter table public.trails drop constraint if exists trails_usuario_tamano;
alter table public.trails add constraint trails_usuario_tamano check (
  source <> 'user' or (char_length(coalesce(description, '')) <= 5000 and jsonb_typeof(points) = 'array' and jsonb_typeof(waypoints) = 'array'
    and jsonb_array_length(points) between 2 and 40000 and jsonb_array_length(waypoints) <= 200
    and start_lat between -90 and 90 and start_lon between -180 and 180)) not valid;

create or replace function public.limite_diario()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
declare n int; quien uuid := auth.uid();
begin
  if quien is null then return new; end if;  -- tareas del servidor
  if tg_table_name = 'comments' then
    select count(*) into n from public.comments where user_id = quien and created_at > now() - interval '10 minutes';
    if n >= 10 then raise exception 'Has escrito demasiados comentarios seguidos. Espera unos minutos.'; end if;
  elsif tg_table_name = 'trails' then
    select count(*) into n from public.trails where user_id = quien and created_at > now() - interval '1 day';
    if n >= 40 then raise exception 'Has publicado demasiadas rutas hoy. Prueba mañana.'; end if;
  elsif tg_table_name = 'reports' then
    select count(*) into n from public.reports where reporter_id = quien and created_at > now() - interval '1 day';
    if n >= 30 then raise exception 'Has enviado demasiadas denuncias hoy.'; end if;
  end if;
  new.created_at := now();  -- la fecha la pone el servidor
  return new;
end $$;
revoke execute on function public.limite_diario() from public, anon, authenticated;
drop trigger if exists limite_comentarios on public.comments;
create trigger limite_comentarios before insert on public.comments for each row execute function public.limite_diario();
drop trigger if exists limite_rutas on public.trails;
create trigger limite_rutas before insert on public.trails for each row execute function public.limite_diario();
drop trigger if exists limite_denuncias on public.reports;
create trigger limite_denuncias before insert on public.reports for each row execute function public.limite_diario();

-- ---------- 7. Borrar la cuenta desde la app ----------
-- Las fotos las borra antes la app con la API de Storage; el resto se va en cascada con el usuario.
create or replace function public.borrar_mi_cuenta()
returns void language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if auth.uid() is null then raise exception 'Hay que iniciar sesión'; end if;
  delete from auth.users where id = auth.uid();
end $$;
revoke execute on function public.borrar_mi_cuenta() from public, anon;
grant execute on function public.borrar_mi_cuenta() to authenticated;

-- ---------- 8. Índices que faltaban ----------
create index if not exists comments_trail_idx on public.comments (trail_id, created_at);
create index if not exists comments_user_idx on public.comments (user_id);
create index if not exists claps_user_idx on public.claps (user_id);
create index if not exists follows_followee_idx on public.follows (followee_id);

-- ---------- 8b. Valoraciones y estado del camino ----------
create table if not exists public.ratings (
  trail_id uuid not null references public.trails(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  stars smallint not null check (stars between 1 and 5),
  created_at timestamptz not null default now(),
  primary key (trail_id, user_id)
);
create index if not exists ratings_user_idx on public.ratings (user_id);
alter table public.ratings enable row level security;
drop policy if exists "valoraciones visibles" on public.ratings;
create policy "valoraciones visibles" on public.ratings for select using (exists (select 1 from public.trails t where t.id = trail_id));
drop policy if exists "valorar" on public.ratings;
create policy "valorar" on public.ratings for insert to authenticated with check ((select auth.uid()) = user_id and public.puede_comentar(trail_id));
drop policy if exists "cambiar mi valoracion" on public.ratings;
create policy "cambiar mi valoracion" on public.ratings for update to authenticated
  using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id and public.puede_comentar(trail_id));
drop policy if exists "quitar mi valoracion" on public.ratings;
create policy "quitar mi valoracion" on public.ratings for delete to authenticated using ((select auth.uid()) = user_id);
revoke all on public.ratings from anon, authenticated;
grant select on public.ratings to anon, authenticated;
grant insert, delete, update on public.ratings to authenticated;

-- Cómo está el camino, según quien acaba de hacerlo: se elige al comentar
alter table public.comments add column if not exists conditions text[] not null default '{}';
alter table public.comments drop constraint if exists comments_estado;
alter table public.comments add constraint comments_estado check (
  conditions <@ array['bien','barro','nieve','hielo','cortado','maleza','mal_senalizado','fuente_seca','desprendimiento']::text[] and cardinality(conditions) <= 6);
create or replace view public.comment_feed with (security_invoker = on) as
select c.id, c.trail_id, c.user_id, p.username, c.text, c.created_at, c.conditions
from public.comments c join public.profiles p on p.id = c.user_id;
grant select on public.comment_feed to anon, authenticated;

-- ---------- 9. Listado de rutas: misma vista, con el nombre nuevo ----------
create or replace view public.trail_feed with (security_invoker = on) as
select t.id, t.user_id,
  coalesce(p.username, case t.source
    when 'fedme' then 'Senderos homologados FEDME' when 'osm' then 'Senderos homologados (OpenStreetMap)'
    when 'ign' then 'Senderos homologados (IGN)' when 'junta' then 'Junta de Andalucía' else 'Ivaruta' end) as username,
  t.name, t.description, t.activity, t.difficulty, t.distance_m, t.elev_gain_m, t.elev_loss_m, t.max_ele_m, t.min_ele_m,
  t.moving_time_s, t.total_time_s, t.circular, t.start_lat, t.start_lon, t.cover_url,
  f.n::int as photo_count,
  jsonb_array_length(t.waypoints) as waypoint_count,
  a.n::int as claps_count,
  c.n::int as comments_count,
  least(100::bigint, 10
    + case when char_length(t.description) > 300 then 12 when char_length(t.description) > 80 then 8 when char_length(t.description) > 0 then 3 else 0 end
    + least(f.n, 5) * 3 + least(jsonb_array_length(t.waypoints), 5) * 2 + least(a.n * 3, 30) + least(c.n * 4, 20)
    + case when t.source <> 'user' then 20 else 0 end)::int as trail_rank,
  t.created_at, t.source, t.trail_type, t.ref, t.province, t.town, t.operator, t.source_url, t.attribution, t.community,
  t.cover_attribution, t.cover_page,
  r.media::float8 as rating, r.n::int as ratings_count
from public.trails t
left join public.profiles p on p.id = t.user_id
cross join lateral (select count(*) n, round(avg(x.stars), 1) media from public.ratings x where x.trail_id = t.id) r
cross join lateral (select count(*) n from jsonb_array_elements(t.waypoints) w where w->>'photo' is not null) f
cross join lateral (select count(*) n from public.claps x where x.trail_id = t.id) a
cross join lateral (select count(*) n from public.comments x where x.trail_id = t.id) c
where t.is_public or t.user_id = (select auth.uid());

-- ---------- 9b. Seguimiento en directo ----------
-- Quien graba puede enseñar por dónde va a quien tenga el enlace. El enlace lleva una clave imposible de adivinar,
-- la tabla no se puede leer directamente y todo se borra solo al caducar.
create table if not exists public.live_sessions (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.profiles(id) on delete cascade,
  token text not null unique,
  name text not null check (char_length(name) between 1 and 80),
  route jsonb not null default '[]' check (jsonb_typeof(route) = 'array' and jsonb_array_length(route) <= 1500),
  track jsonb not null default '[]',
  battery smallint,
  distance_m double precision not null default 0,
  paused boolean not null default false,
  started_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  ended_at timestamptz,
  expires_at timestamptz not null
);
create index if not exists live_user_idx on public.live_sessions (user_id);
create index if not exists live_caduca_idx on public.live_sessions (expires_at);
alter table public.live_sessions enable row level security;
revoke all on public.live_sessions from anon, authenticated;

create or replace function public.vivo_empieza(nombre text, ruta jsonb default '[]')
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare quien uuid := auth.uid(); s public.live_sessions;
begin
  if quien is null then raise exception 'Inicia sesión para compartir dónde estás'; end if;
  delete from public.live_sessions where expires_at < now();
  update public.live_sessions set ended_at = now(), expires_at = now() + interval '6 hours' where user_id = quien and ended_at is null;
  if (select count(*) from public.live_sessions where user_id = quien) >= 20 then raise exception 'Has compartido demasiadas veces hoy. Prueba mañana.'; end if;
  insert into public.live_sessions (user_id, token, name, route, expires_at)
  values (quien, replace(gen_random_uuid()::text || gen_random_uuid()::text, '-', ''), left(coalesce(nullif(trim(nombre), ''), 'Una ruta'), 80), coalesce(ruta, '[]'), now() + interval '24 hours')
  returning * into s;
  return jsonb_build_object('id', s.id, 'token', s.token);
end $$;

-- Añade puntos ([[lat, lon, altitud, segundos de época], …]). Devuelve false si ya no se comparte.
create or replace function public.vivo_envia(sesion uuid, puntos jsonb, distancia double precision default 0, bateria integer default null, en_pausa boolean default false)
returns boolean language plpgsql security definer set search_path = public, pg_temp as $$
declare s public.live_sessions;
begin
  select * into s from public.live_sessions where id = sesion and user_id = auth.uid() and ended_at is null and expires_at > now() for update;
  if not found then return false; end if;
  if jsonb_typeof(puntos) is distinct from 'array' or jsonb_array_length(puntos) > 500 then raise exception 'Demasiados puntos en un envío'; end if;
  if exists (select 1 from jsonb_array_elements(puntos) p where jsonb_typeof(p) <> 'array' or jsonb_array_length(p) <> 4
             or not (jsonb_typeof(p->0) = 'number' and jsonb_typeof(p->1) = 'number' and jsonb_typeof(p->2) = 'number' and jsonb_typeof(p->3) = 'number')) then
    raise exception 'Puntos no válidos'; end if;
  update public.live_sessions set
    track = case when jsonb_array_length(track) > 6000 then track else track || puntos end,
    distance_m = greatest(0, coalesce(distancia, 0)), battery = least(100, greatest(0, bateria)), paused = coalesce(en_pausa, false),
    updated_at = now(), expires_at = greatest(expires_at, now() + interval '12 hours')
  where id = sesion;
  return true;
end $$;

create or replace function public.vivo_termina(sesion uuid)
returns void language sql security definer set search_path = public, pg_temp as $$
  update public.live_sessions set ended_at = coalesce(ended_at, now()), expires_at = least(expires_at, now() + interval '6 hours') where id = sesion and user_id = auth.uid()
$$;

-- Lo que ve quien abre el enlace. Sin la clave exacta no devuelve nada.
create or replace function public.vivo_mira(clave text, desde integer default 0)
returns jsonb language sql stable security definer set search_path = public, pg_temp as $$
  select jsonb_build_object('nombre', s.name, 'quien', p.username, 'ruta', case when desde > 0 then '[]'::jsonb else s.route end,
    'puntos', coalesce((select jsonb_agg(e order by i) from jsonb_array_elements(s.track) with ordinality as x(e, i) where i > desde), '[]'::jsonb),
    'total', jsonb_array_length(s.track), 'distancia', s.distance_m, 'bateria', s.battery, 'pausa', s.paused,
    'empezo', s.started_at, 'actualizado', s.updated_at, 'termino', s.ended_at, 'ahora', now())
  from public.live_sessions s join public.profiles p on p.id = s.user_id
  where char_length(clave) = 64 and s.token = clave and s.expires_at > now()
$$;
revoke execute on function public.vivo_empieza(text, jsonb), public.vivo_envia(uuid, jsonb, double precision, integer, boolean), public.vivo_termina(uuid), public.vivo_mira(text, integer) from public, anon, authenticated;
grant execute on function public.vivo_empieza(text, jsonb), public.vivo_envia(uuid, jsonb, double precision, integer, boolean), public.vivo_termina(uuid) to authenticated;
grant execute on function public.vivo_mira(text, integer) to anon, authenticated;

-- Lo caducado se borra cada hora aunque nadie vuelva a compartir
do $$ begin
  if exists (select 1 from pg_extension where extname = 'pg_cron') then
    perform cron.schedule('ivaruta-vivo-caducado', '7 * * * *', 'delete from public.live_sessions where expires_at < now()');
  end if;
end $$;

-- ---------- 10. Fotos ----------
-- Las fotos se siguen viendo por su enlace. Lo que ya no se puede es pedir la lista de todas las de todo el mundo.
drop policy if exists "fotos publicas" on storage.objects;
drop policy if exists "ver la lista de mis fotos" on storage.objects;
create policy "ver la lista de mis fotos" on storage.objects for select to authenticated
  using (bucket_id = 'photos' and (storage.foldername(name))[1] = (select auth.uid())::text);
drop policy if exists "subir mis fotos" on storage.objects;
create policy "subir mis fotos" on storage.objects for insert to authenticated
  with check (bucket_id = 'photos' and (storage.foldername(name))[1] = (select auth.uid())::text);
drop policy if exists "borrar mis fotos" on storage.objects;
create policy "borrar mis fotos" on storage.objects for delete to authenticated
  using (bucket_id = 'photos' and (storage.foldername(name))[1] = (select auth.uid())::text);

-- ---------- 11. Altitudes rotas en los datos oficiales ----------
-- Unos veinte archivos traen huecos de altitud (0, -9999 o un valor de relleno): «De Ronda a Benaoján» salía con
-- 39.395 m de subida. Se marcan para que la tarea «altitud», que ya existe, las calcule con un modelo del terreno.
update public.trails t set needs_elevation = true
from (
  select id, min((p->>'ele')::float) minimo, percentile_cont(0.5) within group (order by (p->>'ele')::float) mediana,
         count(*) filter (where (p->>'ele')::float = 0) ceros
  from public.trails, jsonb_array_elements(points) p where source = 'fedme' group by id
) e
where e.id = t.id and not t.needs_elevation
  and coalesce(t.attribution, '') !~ 'Copernicus'   -- ya recalculadas
  and (e.minimo < -20 or (e.ceros > 0 and e.mediana > 50) or t.elev_gain_m > 0.35 * t.distance_m);
