-- Standard, cross-platform diagnostic log, replacing the ad-hoc JSON-in-"detail" shape that drm_logs grew into.
-- Typed columns instead of a JSON blob, so a normal SELECT/filter can be run without json-casting first.
-- drm_logs is left alone -- this is additive, not a migration of existing rows.
create table public.app_logs (
  id bigserial primary key,
  created_at timestamptz not null default now(),
  device_id text not null,
  session text not null,
  platform text not null,
  model text,
  os_version text,
  app_version text,
  signed_in boolean,
  tag text not null,
  event text not null,
  message text
);

alter table public.app_logs enable row level security;

-- Same access model as drm_logs: the app ships the anon key, so it needs insert; anon select lets a quick
-- debugging script read it back the same way without a service-role key.
create policy "insert only" on public.app_logs for insert to anon with check (true);
create policy "anon can read for debug" on public.app_logs for select to anon using (true);

create index app_logs_device_id_idx on public.app_logs (device_id);
create index app_logs_created_at_idx on public.app_logs (created_at);
