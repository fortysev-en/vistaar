-- Admin-managed Free TV playlist sources. Edit rows in the Supabase Table Editor.
-- RLS is enabled with no policies, so the anon/authenticated roles (the key shipped
-- in the app) cannot read this table at all -- only the free-playlist Edge Function,
-- using the service_role key, can.
create table public.free_playlists (
  id bigserial primary key,
  url text not null,
  label text,
  sort_order int not null default 0,
  enabled boolean not null default true,
  created_at timestamptz not null default now()
);

alter table public.free_playlists enable row level security;

-- Seed with the current default so Free TV keeps working immediately after deploy.
insert into public.free_playlists (url, label, sort_order) values
  ('https://iptv-org.github.io/iptv/countries/in.m3u', 'India (iptv-org)', 0);
