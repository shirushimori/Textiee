-- Run after 0001_textiee_chat.sql (safe to rerun).
alter table public.profiles add column if not exists socials jsonb not null default '[]'::jsonb;
alter table public.profiles add column if not exists phone text;

-- Public avatars bucket (profile photos are not E2E message content).
insert into storage.buckets (id, name, public, file_size_limit)
values ('avatars', 'avatars', true, 5242880)
on conflict (id) do update set public = true, file_size_limit = 5242880;

drop policy if exists "textiee avatars read" on storage.objects;
drop policy if exists "textiee avatars write" on storage.objects;
drop policy if exists "textiee avatars update" on storage.objects;

create policy "textiee avatars read"
  on storage.objects for select
  using (bucket_id = 'avatars');

create policy "textiee avatars write"
  on storage.objects for insert to authenticated
  with check (
    bucket_id = 'avatars'
    and (storage.foldername(name))[1] = (select public.textiee_user_id())
  );

create policy "textiee avatars update"
  on storage.objects for update to authenticated
  using (
    bucket_id = 'avatars'
    and (storage.foldername(name))[1] = (select public.textiee_user_id())
  );
