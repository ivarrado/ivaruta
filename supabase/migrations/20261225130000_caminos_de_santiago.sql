-- =====================================================================
-- Caminos de Santiago oficiales: los de España y los de Francia y Portugal que llegan a ella (función importar-caminos).
-- Se puede ejecutar más de una vez. No toca ninguna de las rutas que ya había.
-- Para quitarlos: delete from public.trails where source = 'camino';
-- =====================================================================

-- Un camino por fila. «firma» cambia cuando el IGN actualiza alguna de sus etapas, y entonces se vuelve a importar.
create table if not exists public.caminos_queue (
  camino text primary key,          -- ES03a
  nombre text not null,
  etapas int not null,
  firma text not null,
  status text not null default 'pending' check (status in ('pending', 'done', 'error')),
  info text,
  updated_at timestamptz not null default now()
);
alter table public.caminos_queue enable row level security;   -- sin reglas: solo la usa el servidor
revoke all on public.caminos_queue from anon, authenticated;

create or replace function public.ivaruta_caminos(parametros text)
returns bigint language sql security definer set search_path = public, net as $$
  select net.http_post(
    url := 'https://hfsddqiybpzvhubdfuse.supabase.co/functions/v1/importar-caminos?' || parametros,
    headers := jsonb_build_object('Content-Type', 'application/json',
                                  'x-import-token', (select value from public.app_secrets where name = 'import_token')),
    body := '{}'::jsonb, timeout_milliseconds := 150000);
$$;
revoke execute on function public.ivaruta_caminos(text) from public, anon, authenticated;

-- Misma vista, con el nombre de la fuente nueva. Las etapas de fuera de España salen después de las de aquí
-- en «Más populares», que es lo que se ve al abrir la app sin ubicación.
create or replace view public.trail_feed with (security_invoker = on) as
select t.id, t.user_id,
  coalesce(p.username, case t.source
    when 'fedme' then 'Senderos homologados FEDME' when 'osm' then 'Senderos homologados (OpenStreetMap)'
    when 'ign' then 'Senderos homologados (IGN)' when 'junta' then 'Junta de Andalucía'
    when 'camino' then 'Caminos de Santiago (FEAACS e IGN)' else 'Ivaruta' end) as username,
  t.name, t.description, t.activity, t.difficulty, t.distance_m, t.elev_gain_m, t.elev_loss_m, t.max_ele_m, t.min_ele_m,
  t.moving_time_s, t.total_time_s, t.circular, t.start_lat, t.start_lon, t.cover_url,
  f.n::int as photo_count,
  jsonb_array_length(t.waypoints) as waypoint_count,
  a.n::int as claps_count,
  c.n::int as comments_count,
  least(100::bigint, 10
    + case when char_length(t.description) > 300 then 12 when char_length(t.description) > 80 then 8 when char_length(t.description) > 0 then 3 else 0 end
    + least(f.n, 5) * 3 + least(jsonb_array_length(t.waypoints), 5) * 2 + least(a.n * 3, 30) + least(c.n * 4, 20)
    + case when t.source = 'camino' and t.community in ('Francia', 'Portugal') then 10 when t.source <> 'user' then 20 else 0 end)::int as trail_rank,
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

-- Los pendientes, poco a poco; y cada lunes se mira si el IGN ha cambiado algo
do $$ begin
  if exists (select 1 from pg_extension where extname = 'pg_cron') then
    perform cron.schedule('ivaruta-caminos', '* * * * *', $c$ select public.ivaruta_caminos('modo=caminos&lote=6') where exists (select 1 from public.caminos_queue where status = 'pending') $c$);
    perform cron.schedule('ivaruta-caminos-semanal', '47 4 * * 1', $c$ select public.ivaruta_caminos('modo=lista') $c$);
  end if;
end $$;
