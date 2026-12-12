-- Textiee chunk 2: chats, temporary encrypted messages, signaling, profiles.
-- Run this once in the Supabase SQL editor (or `supabase db push`).
-- Auth model: Clerk third-party auth. Supabase trusts Clerk session tokens,
-- and every row check compares text against the Clerk `sub` claim.

create extension if not exists pgcrypto;

-- ---------------------------------------------------------------------------
-- Helpers
-- ---------------------------------------------------------------------------

create or replace function public.textiee_user_id()
returns text
language sql
stable
as $$
  select nullif(auth.jwt() ->> 'sub', '')
$$;

comment on function public.textiee_user_id() is
  'Clerk user id from the verified session token.';

-- ---------------------------------------------------------------------------
-- Profiles
-- ---------------------------------------------------------------------------

create table if not exists public.profiles (
  user_id      text primary key,
  username     text unique check (username is null or username ~ '^[a-z0-9_]{3,32}$'),
  display_name text check (display_name is null or char_length(display_name) <= 64),
  bio          text check (bio is null or char_length(bio) <= 280),
  avatar_url   text,
  public_key   text, -- base64 Tink public keyset, safe to share
  last_seen_at timestamptz,
  created_at   timestamptz not null default now(),
  updated_at   timestamptz not null default now()
);

alter table public.profiles enable row level security;

create policy "profiles are readable by signed in users"
  on public.profiles for select to authenticated
  using (true);

create policy "users insert their own profile"
  on public.profiles for insert to authenticated
  with check (user_id = (select public.textiee_user_id()));

create policy "users update their own profile"
  on public.profiles for update to authenticated
  using (user_id = (select public.textiee_user_id()))
  with check (user_id = (select public.textiee_user_id()));

create or replace function public.touch_updated_at()
returns trigger
language plpgsql
as $$
begin
  new.updated_at := now();
  return new;
end;
$$;

drop trigger if exists profiles_touch_updated_at on public.profiles;
create trigger profiles_touch_updated_at
  before update on public.profiles
  for each row execute function public.touch_updated_at();

-- ---------------------------------------------------------------------------
-- Friends
-- ---------------------------------------------------------------------------

create table if not exists public.friends (
  user_id   text not null references public.profiles(user_id) on delete cascade,
  friend_id text not null references public.profiles(user_id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (user_id, friend_id),
  check (user_id <> friend_id)
);

alter table public.friends enable row level security;

create policy "users read their friendships"
  on public.friends for select to authenticated
  using (user_id = (select public.textiee_user_id()));

-- Friendships are only created by accept_friend_request(). No client inserts.
create policy "users remove their friendships"
  on public.friends for delete to authenticated
  using (user_id = (select public.textiee_user_id()));

create table if not exists public.friend_requests (
  id         uuid primary key default gen_random_uuid(),
  from_user  text not null references public.profiles(user_id) on delete cascade,
  to_user    text not null references public.profiles(user_id) on delete cascade,
  status     text not null default 'pending'
             check (status in ('pending', 'accepted', 'declined', 'cancelled')),
  created_at timestamptz not null default now(),
  unique (from_user, to_user),
  check (from_user <> to_user)
);

alter table public.friend_requests enable row level security;

create policy "users read their friend requests"
  on public.friend_requests for select to authenticated
  using (from_user = (select public.textiee_user_id())
         or to_user = (select public.textiee_user_id()));

create policy "users send friend requests"
  on public.friend_requests for insert to authenticated
  with check (
    from_user = (select public.textiee_user_id())
    and to_user <> (select public.textiee_user_id())
    and status = 'pending'
    and exists (select 1 from public.profiles p where p.user_id = to_user)
    and not exists (
      select 1 from public.friends f
      where f.user_id = from_user and f.friend_id = to_user
    )
  );

create policy "users update requests addressed to them"
  on public.friend_requests for update to authenticated
  using (to_user = (select public.textiee_user_id()))
  with check (
    to_user = (select public.textiee_user_id())
    and status in ('accepted', 'declined')
  );

create policy "senders cancel or clear their requests"
  on public.friend_requests for delete to authenticated
  using (from_user = (select public.textiee_user_id()));

-- ---------------------------------------------------------------------------
-- Conversations
-- ---------------------------------------------------------------------------

create table if not exists public.conversations (
  id         uuid primary key default gen_random_uuid(),
  kind       text not null check (kind in ('direct', 'group')),
  title      text check (title is null or char_length(title) <= 80),
  direct_key text unique, -- only for direct chats: least(id)||':'||greatest(id)
  created_by text not null references public.profiles(user_id) on delete cascade,
  created_at timestamptz not null default now()
);

create table if not exists public.conversation_members (
  conversation_id uuid not null references public.conversations(id) on delete cascade,
  user_id         text not null references public.profiles(user_id) on delete cascade,
  joined_at       timestamptz not null default now(),
  primary key (conversation_id, user_id)
);

create or replace function public.is_conversation_member(cid uuid)
returns boolean
language sql
stable
security definer
set search_path = public, pg_temp
as $$
  select exists (
    select 1 from public.conversation_members m
    where m.conversation_id = cid
      and m.user_id = public.textiee_user_id()
  )
$$;

revoke all on function public.is_conversation_member(uuid) from public, anon;
grant execute on function public.is_conversation_member(uuid) to authenticated;

alter table public.conversations enable row level security;
alter table public.conversation_members enable row level security;

create policy "members read their conversations"
  on public.conversations for select to authenticated
  using (
    public.is_conversation_member(id)
    or created_by = (select public.textiee_user_id())
  );

create policy "users create conversations"
  on public.conversations for insert to authenticated
  with check (created_by = (select public.textiee_user_id()));

create policy "members edit their group conversations"
  on public.conversations for update to authenticated
  using (public.is_conversation_member(id))
  with check (public.is_conversation_member(id));

create policy "members read the member list"
  on public.conversation_members for select to authenticated
  using (public.is_conversation_member(conversation_id));

create policy "members add members"
  on public.conversation_members for insert to authenticated
  with check (
    public.is_conversation_member(conversation_id)
    or exists (
      select 1 from public.conversations c
      where c.id = conversation_id
        and c.created_by = (select public.textiee_user_id())
    )
  );

create policy "members leave conversations"
  on public.conversation_members for delete to authenticated
  using (user_id = (select public.textiee_user_id()));

-- Accept a request, become friends, and open (or reuse) the direct conversation.
create or replace function public.accept_friend_request(request_id uuid)
returns uuid
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  req public.friend_requests;
  conv uuid;
  me text := public.textiee_user_id();
begin
  if me is null then
    raise exception 'not signed in';
  end if;

  select * into req
  from public.friend_requests
  where id = request_id and to_user = me and status = 'pending'
  for update;

  if not found then
    raise exception 'friend request not found';
  end if;

  update public.friend_requests set status = 'accepted' where id = req.id;

  insert into public.friends (user_id, friend_id)
  values (req.from_user, req.to_user), (req.to_user, req.from_user)
  on conflict do nothing;

  insert into public.conversations (kind, created_by, direct_key)
  values (
    'direct',
    req.from_user,
    least(req.from_user, req.to_user) || ':' || greatest(req.from_user, req.to_user)
  )
  on conflict (direct_key) do update set direct_key = excluded.direct_key
  returning id into conv;

  insert into public.conversation_members (conversation_id, user_id)
  values (conv, req.from_user), (conv, req.to_user)
  on conflict do nothing;

  return conv;
end;
$$;

revoke all on function public.accept_friend_request(uuid) from public, anon;
grant execute on function public.accept_friend_request(uuid) to authenticated;

-- ---------------------------------------------------------------------------
-- Temporary encrypted messages
-- ---------------------------------------------------------------------------
-- The envelope is produced on the device with the recipient's published key.
-- Supabase only ever stores ciphertext and delivery state, never plaintext.
-- A row lives until the recipient confirms delivery (then the sender deletes
-- it), or until expires_at, whichever comes first.

create table if not exists public.temporary_messages (
  id              uuid primary key default gen_random_uuid(),
  conversation_id uuid not null references public.conversations(id) on delete cascade,
  sender_id       text not null references public.profiles(user_id) on delete cascade,
  recipient_id    text not null references public.profiles(user_id) on delete cascade,
  client_id       uuid not null,
  state           text not null default 'sent' check (state in ('sent', 'delivered')),
  envelope        jsonb not null,
  created_at      timestamptz not null default now(),
  expires_at      timestamptz not null default now() + interval '7 days',
  unique (recipient_id, client_id),
  check (sender_id <> recipient_id)
);

create index if not exists temporary_messages_recipient_idx
  on public.temporary_messages (recipient_id, state, created_at);
create index if not exists temporary_messages_sender_idx
  on public.temporary_messages (sender_id, client_id);
create index if not exists temporary_messages_expiry_idx
  on public.temporary_messages (expires_at);

alter table public.temporary_messages enable row level security;

create policy "participants read their temporary messages"
  on public.temporary_messages for select to authenticated
  using (
    sender_id = (select public.textiee_user_id())
    or recipient_id = (select public.textiee_user_id())
  );

create policy "members send temporary messages"
  on public.temporary_messages for insert to authenticated
  with check (
    sender_id = (select public.textiee_user_id())
    and recipient_id <> (select public.textiee_user_id())
    and public.is_conversation_member(conversation_id)
    and exists (
      select 1 from public.conversation_members m
      where m.conversation_id = conversation_id
        and m.user_id = recipient_id
    )
  );

create policy "recipients confirm delivery"
  on public.temporary_messages for update to authenticated
  using (recipient_id = (select public.textiee_user_id()))
  with check (
    recipient_id = (select public.textiee_user_id())
    and state = 'delivered'
  );

create policy "participants delete delivered messages"
  on public.temporary_messages for delete to authenticated
  using (
    sender_id = (select public.textiee_user_id())
    or recipient_id = (select public.textiee_user_id())
  );

-- Recipients may only flip state to delivered; everything else is immutable.
create or replace function public.temporary_messages_guard()
returns trigger
language plpgsql
as $$
begin
  if new.sender_id <> old.sender_id
     or new.recipient_id <> old.recipient_id
     or new.conversation_id <> old.conversation_id
     or new.client_id <> old.client_id
     or new.envelope <> old.envelope
     or new.created_at <> old.created_at
     or new.expires_at <> old.expires_at then
    raise exception 'only delivery state may change';
  end if;
  return new;
end;
$$;

drop trigger if exists temporary_messages_guard on public.temporary_messages;
create trigger temporary_messages_guard
  before update on public.temporary_messages
  for each row execute function public.temporary_messages_guard();

-- ---------------------------------------------------------------------------
-- WebRTC signaling
-- ---------------------------------------------------------------------------

create table if not exists public.signaling (
  id           bigint generated always as identity primary key,
  call_id      uuid not null,
  sender_id    text not null references public.profiles(user_id) on delete cascade,
  recipient_id text not null references public.profiles(user_id) on delete cascade,
  kind         text not null check (kind in ('offer', 'answer', 'ice', 'bye', 'ringing', 'accept', 'reject')),
  payload      jsonb not null default '{}'::jsonb,
  created_at   timestamptz not null default now(),
  expires_at   timestamptz not null default now() + interval '10 minutes',
  check (sender_id <> recipient_id)
);

create index if not exists signaling_recipient_idx
  on public.signaling (recipient_id, created_at);
create index if not exists signaling_call_idx
  on public.signaling (call_id, created_at);

alter table public.signaling enable row level security;

create policy "participants read signaling"
  on public.signaling for select to authenticated
  using (
    sender_id = (select public.textiee_user_id())
    or recipient_id = (select public.textiee_user_id())
  );

create policy "friends send signaling"
  on public.signaling for insert to authenticated
  with check (
    sender_id = (select public.textiee_user_id())
    and exists (
      select 1 from public.friends f
      where f.user_id = sender_id and f.friend_id = recipient_id
    )
  );

create policy "participants clear signaling"
  on public.signaling for delete to authenticated
  using (
    sender_id = (select public.textiee_user_id())
    or recipient_id = (select public.textiee_user_id())
  );

-- ---------------------------------------------------------------------------
-- Expiry cleanup
-- ---------------------------------------------------------------------------

create or replace function public.cleanup_expired_textiee()
returns void
language sql
security definer
set search_path = public, pg_temp
as $$
  delete from public.temporary_messages
   where expires_at < now()
      or (state = 'delivered' and created_at < now() - interval '1 hour');

  delete from public.signaling where expires_at < now();

  delete from public.friend_requests
   where status <> 'pending' and created_at < now() - interval '30 days';

  delete from public.temporary_messages tm
   where not exists (
     select 1 from public.conversations c where c.id = tm.conversation_id
   );
$$;

revoke all on function public.cleanup_expired_textiee() from public, anon, authenticated;

do $$
begin
  if exists (select 1 from pg_extension where extname = 'pg_cron') then
    perform cron.unschedule('textiee-cleanup')
      where exists (select 1 from cron.job where jobname = 'textiee-cleanup');
    perform cron.schedule('textiee-cleanup', '*/5 * * * *',
      'select public.cleanup_expired_textiee()');
  end if;
end;
$$;

-- ---------------------------------------------------------------------------
-- Realtime
-- ---------------------------------------------------------------------------

alter table public.temporary_messages replica identity full;
alter table public.signaling replica identity full;

do $$
begin
  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime' and schemaname = 'public'
      and tablename = 'temporary_messages'
  ) then
    alter publication supabase_realtime add table public.temporary_messages;
  end if;

  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime' and schemaname = 'public'
      and tablename = 'signaling'
  ) then
    alter publication supabase_realtime add table public.signaling;
  end if;
end;
$$;

-- ---------------------------------------------------------------------------
-- Encrypted attachments bucket
-- ---------------------------------------------------------------------------
-- Clients encrypt bytes before upload. Objects live under
-- <conversation_id>/<client_id>/<name>. Storage stays ciphertext only.

insert into storage.buckets (id, name, public, file_size_limit)
values ('attachments', 'attachments', false, 26214400)
on conflict (id) do update set public = false, file_size_limit = 26214400;

drop policy if exists "textiee attachments read" on storage.objects;
drop policy if exists "textiee attachments write" on storage.objects;
drop policy if exists "textiee attachments delete" on storage.objects;

create policy "textiee attachments read"
  on storage.objects for select to authenticated
  using (
    bucket_id = 'attachments'
    and (storage.foldername(name))[1] ~ '^[0-9a-fA-F-]{36}$'
    and public.is_conversation_member(((storage.foldername(name))[1])::uuid)
  );

create policy "textiee attachments write"
  on storage.objects for insert to authenticated
  with check (
    bucket_id = 'attachments'
    and (storage.foldername(name))[1] ~ '^[0-9a-fA-F-]{36}$'
    and public.is_conversation_member(((storage.foldername(name))[1])::uuid)
  );

create policy "textiee attachments delete"
  on storage.objects for delete to authenticated
  using (
    bucket_id = 'attachments'
    and (storage.foldername(name))[1] ~ '^[0-9a-fA-F-]{36}$'
    and public.is_conversation_member(((storage.foldername(name))[1])::uuid)
  );

-- ---------------------------------------------------------------------------
-- Grants (Supabase applies these by default; explicit for clarity)
-- ---------------------------------------------------------------------------

grant select, insert, update, delete on public.profiles to authenticated;
grant select, delete on public.friends to authenticated;
grant select, insert, update, delete on public.friend_requests to authenticated;
grant select, insert, update on public.conversations to authenticated;
grant select, insert, delete on public.conversation_members to authenticated;
grant select, insert, update, delete on public.temporary_messages to authenticated;
grant select, insert, delete on public.signaling to authenticated;
