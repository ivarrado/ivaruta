-- =====================================================================
-- El Camino de Santiago desde casa: la red con la que la app encadena etapas hasta Santiago.
-- La hace la función red-caminos a partir de los trazados oficiales. Se puede ejecutar más de una vez.
-- Para quitarlo: select cron.unschedule('ivaruta-caminos-red'); drop function public.ivaruta_red_caminos; drop table public.caminos_red;
-- =====================================================================
create table if not exists public.caminos_red (
  id smallint primary key default 1 check (id = 1),   -- una sola fila
  datos jsonb not null,
  updated_at timestamptz not null default now()
);
alter table public.caminos_red enable row level security;
drop policy if exists "la red de Caminos es de todos" on public.caminos_red;
create policy "la red de Caminos es de todos" on public.caminos_red for select using (true);
revoke all on public.caminos_red from anon, authenticated;
grant select on public.caminos_red to anon, authenticated;

create or replace function public.ivaruta_red_caminos()
returns bigint language sql security definer set search_path = public, net as $$
  select net.http_post(
    url := 'https://hfsddqiybpzvhubdfuse.supabase.co/functions/v1/red-caminos',
    headers := jsonb_build_object('Content-Type', 'application/json',
                                  'x-import-token', (select value from public.app_secrets where name = 'import_token')),
    body := '{}'::jsonb, timeout_milliseconds := 60000);
$$;
revoke execute on function public.ivaruta_red_caminos() from public, anon, authenticated;

-- Los lunes, una hora después de mirar si el IGN ha cambiado algo
do $$ begin
  if exists (select 1 from pg_extension where extname = 'pg_cron') then
    perform cron.schedule('ivaruta-caminos-red', '47 5 * * 1', $c$ select public.ivaruta_red_caminos() $c$);
  end if;
end $$;
