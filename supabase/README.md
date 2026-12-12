# Textiee backend setup (Supabase + Clerk)

## 1. Run the schema

In the Supabase dashboard for the project, open **SQL Editor** and run the
contents of [`0001_textiee_chat.sql`](./0001_textiee_chat.sql) once.

It creates:

- `profiles` — Clerk user id, `@username`, avatar, public encryption key
- `friends` / `friend_requests` — send, accept, auto-create the direct chat
- `conversations` / `conversation_members` — 1:1 and group chats
- `temporary_messages` — E2E-encrypted envelopes, deleted after delivery
- `signaling` — WebRTC offer/answer/ICE rows, expiring after 10 minutes
- encrypted `attachments` storage bucket with member-only RLS
- RLS on every table, keyed to the Clerk `sub` claim
- optional `pg_cron` cleanup of expired rows and ciphertext

## 2. Trust Clerk tokens

Clerk session tokens already include `role: authenticated` (configured for
this instance). In Supabase:

1. **Authentication → Third-party auth → Clerk**
2. Domain: `relaxed-bluegill-2845.clerk.accounts.dev` (exactly as shown by the app's diagnostics)
3. Save.

That lets the app call PostgREST, Storage and Realtime with the Clerk session
token. The app sends it as the Supabase access token; no Supabase Auth users
are needed.

## 3. Project credentials for the app

The app needs only the public values:

- **Project URL** — `https://<project-ref>.supabase.co`
- **anon / publishable key** — safe to embed in the APK

The `service_role` key is never used by the app and must not be shared.

## 4. Realtime

The SQL adds `temporary_messages` and `signaling` to the `supabase_realtime`
publication. This build polls those tables every couple of seconds, so Realtime
is optional; enabling it is harmless.

## 5. Testing chunk 2 (two accounts)

1. Install `Textiee-chat-debug.apk` on two Android phones (or one phone and one
   emulator with an arm image; the APK includes arm64-v8a and armeabi-v7a).
2. Sign in on both with different email addresses and complete the Clerk code.
3. On phone A: **Chats → add-person button → search for B's `@username` → Add**.
4. On phone B: open **Chats**; accept the request in the *Friend requests*
   section. Both phones now show the direct chat.
5. Open the same chat on both phones. The header shows **Online** once the
   WebRTC data channel is up (a few seconds). Send text in both directions.
   Message states go `sending → sent → delivered` (double tick).
6. Attach a photo or file with the paperclip. It is encrypted on the device,
   uploaded as ciphertext, downloaded and decrypted by the recipient, then the
   server copy and object are deleted after confirmed delivery.
7. Close the chat on B and send from A. A stores a temporary ciphertext row.
   Reopen the chat on B: the message arrives, is acknowledged, and the server
   row is deleted. The chat list preview updates on the next refresh.
8. Turn off Wi-Fi/data on one phone, send, then turn it back on. Failed
   messages show **Tap to retry**; tapping retries with the same `client_id`, so
   duplicates are ignored.
9. Kill both apps and reopen: local messages expire after 7 days and no chat
   history is fetched from Supabase, only undelivered ciphertext.

## 6. Threat model notes

- Supabase stores ciphertext envelopes plus recipient ids and timestamps. It
  never receives plaintext, attachment bytes, or private keys.
- The identity private key is generated on the device and wrapped by Android
  Keystore. If Keystore is unavailable the keyset is stored app-private instead.
- The publishable key is the only Supabase credential in the APK. Rotate any
  secret key that was ever pasted into chat, and never ship `service_role`.

