-- Public storage for app-update manifests and installers, replacing the GitHub Releases check. One bucket,
-- one folder per OS (android/, webos/, tizen/), each with an update.json the app polls plus (for Android) the
-- APK itself. Public + anon-readable: the update check runs before the viewer is ever signed in.
insert into storage.buckets (id, name, public)
values ('vistaar-releases', 'vistaar-releases', true)
on conflict (id) do nothing;

create policy "anon can read release files"
on storage.objects for select
to anon
using (bucket_id = 'vistaar-releases');
