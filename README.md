# Textiee

private chat + calls for Android. now free software under **GPL-3.0-or-later**.

Textiee is a little Android app I'm building because I wanted a chat app that doesn't make me think about "the cloud" every time I send a meme. messages are encrypted on the device, calls go peer-to-peer over WebRTC, and Supabase mostly just sees ciphertext and delivery info. if the other person is online stuff goes over a WebRTC data channel; if they're offline it waits as an encrypted blob and gets deleted once it's delivered. that's the idea anyway. it's still rough around the edges.

**heads up:** there's a [rude japanese section](#悪口-rude-japanese--warning) near the bottom with swearing and insults. skip it if that's not your thing, and please don't say any of it to your 先生 lol. the rest of the README has N5 Japanese notes too.

## what it does

- 1:1 and group chats — text, photos, videos, audio, and other files
- E2E encrypted messages — fresh AES-256-GCM content key per message, wrapped once per member with their ECIES P-256 public key using Google Tink
- local message mirror encrypted at rest (Tink AEAD + Android Keystore), pruned after 7 days / 300 messages per chat
- offline delivery, sort of — online members get the envelope over WebRTC; everyone else gets a temporary encrypted row in Supabase, acks mark it delivered, and the row is deleted
- attachments — encrypted on-device, uploaded as ciphertext to a private Supabase Storage bucket, downloaded and decrypted by members, then deleted after delivery
- voice/video calls over WebRTC with mute, speaker, camera toggle, switch camera, and screen share
- friend requests by `@username`; accepting one creates the DM
- profile with avatar, bio, phone, social links (Instagram, X, YouTube, whatever — just a label + handle/URL), and your public encryption key
- pinned chats, call history, and notifications for new messages / incoming calls
- tiny download page in `site/`

## what it doesn't do yet

- Android only. no iOS, web, or desktop client (the `site/` thing is just a download page)
- calls only work in direct chats right now, not groups
- no FCM/push yet. the app uses a foreground service + polling every couple seconds (messages 2.5s, signaling 1s), so don't expect WhatsApp-level instant/battery magic
- debug APK only, no release signing sorted out
- no test suite yet
- stuff like TURN credentials and the dev project's keys are hardcoded, so read "run your own" below before shipping your own build

## how it's built

- **App:** Kotlin, Jetpack Compose + Material 3, AGP 9.2.1, Kotlin 2.3.21, Java 17, min SDK 26, compile/target SDK 36
- **Auth:** Clerk Android SDK (`clerk-android-ui`)
- **Backend:** Supabase Postgres + RLS + Storage, trusting Clerk session JWTs through Supabase third-party auth
- **Calls + realtime:** WebRTC (`io.github.webrtc-sdk:android`), Ktor/OkHttp for PostgREST + Storage, kotlinx.serialization
- **Crypto:** Google Tink, Android Keystore (falls back to an app-private keyset if Keystore isn't available)

how messages work, in one breath: `CryptoManager` makes a random AES-256-GCM key + IV per message, encrypts the JSON payload, wraps the content key for each member with their published ECIES key, and sends an `Envelope`. `ChatEngine` tries each online member's WebRTC data channel first; anyone not acked within 2.5s gets a `temporary_messages` row. recipients mark it delivered; senders poll for that, mark it delivered locally, and delete the row. Supabase stores `keys`, `iv`, and `data`, never the plaintext.

more backend detail is in [`supabase/README.md`](supabase/README.md).

## run your own

The repo currently has my dev project's **publishable** keys checked in (`app/src/main/res/values/clerk.xml` and `app/src/main/res/values/supabase.xml`). they're not secrets — publishable keys are meant to ship in the APK — but they point at my Clerk/Supabase projects. for your own instance, make your own and swap them.

1. Make a Supabase project. In the SQL editor run `supabase/0001_textiee_chat.sql`, then `supabase/0002_profile_socials.sql`.
2. Make a Clerk project (email sign-in is what the app expects). In Supabase go to **Authentication → Third-party auth → Clerk** and add your Clerk domain (the current dev one is `relaxed-bluegill-2845.clerk.accounts.dev`).
3. Update `app/src/main/res/values/clerk.xml` with your Clerk publishable key and `app/src/main/res/values/supabase.xml` with your Supabase URL + publishable key. don't put a `service_role` key in the app — it never needs one.
4. Swap the STUN/TURN servers in `app/src/main/java/com/textiee/app/rtc/ChatPeer.kt` if you don't want to rely on the public OpenRelay credentials that are baked in right now.
5. Build.

```bash
# needs JDK 17+, Android SDK platform 36, and a local.properties with sdk.dir=...
./gradlew :app:assembleDebug
# output: app/build/outputs/apk/debug/app-debug.apk

# or, on my linux setup, this builds and copies the apk to ~/Downloads/Textiee/
./build.sh
```

the download site is just static HTML. `./deploy-site.sh` copies the debug APK into `site/` and runs `npx vercel deploy --yes --prod`; adjust or ignore it if you don't use Vercel.

to test the actual chat/call flow with two accounts, follow steps 5–9 in [`supabase/README.md`](supabase/README.md).

## repo layout

- `app/` — Android app (Kotlin + Compose)
- `supabase/` — SQL schema/RLS and backend setup notes
- `site/` — tiny static download page (APK is gitignored)
- `build.sh` — build APK + copy to `~/Downloads/Textiee/Textiee-chat-debug.apk`
- `deploy-site.sh` — copy APK to `site/` + deploy to Vercel
- `gradlew`, `gradle/` — Gradle wrapper (9.4.1)

## 日本語 (N5 レベル)

Textiee は Android の アプリです。
ともだちと チャットが できます。
メッセージと しゃしんと どうがと ファイルを おくります。
でんわと ビデオ通話も できます。
メッセージは あんぜんです。サーバーは メッセージを よむことが できません。
でも、まだ テスト中です。すみません。

## n5 japanese warm-up (app edition)

- これは Textiee です。 — this is Textiee.
- これは なんですか。 — what is this?
- チャットが できます。 — you can chat.
- メッセージを おくります。 — i send a message.
- メッセージを よみます。 — i read a message.
- ともだちと はなします。 — i talk with friends.
- でんわを かけます。 — i make a phone call.
- しゃしんを とります。 — i take a photo.
- どうがを みます。 — i watch a video.
- ファイルを おくります。 — i send a file.
- これは いくらですか。 — how much is this? (0えん lol)
- これは むずかしいですか。 — is this difficult? (はい、ちょっと…)
- すみません、わかりません。 — sorry, i don't understand.
- もういちど おねがいします。 — one more time, please.
- ゆっくり はなしてください。 — please speak slowly.
- きょうは いい てんきですね。 — nice weather today, huh.
- あしたも べんきょうします。 — i'll study tomorrow too.
- がんばります。 — i'll do my best.

## 悪口 (rude japanese) — warning

swears and insults below. fine to recognize in anime/manga, not fine to throw at strangers, teachers, coworkers, or anyone you're not actually close with. tone matters a lot in japanese. i left out identity-based slurs on purpose — this is just everyday rude words, insults, and rough slang. please don't be a jerk with it.

- **ばか (baka)** — idiot / dummy. joking between close friends or starting a fight, depends on tone.
- **あほ (aho)** — idiot. common in kansai, often sounds a bit softer/funnier there.
- **うざい (uzai)** — annoying / so irritating.
- **きもい (kimoi)** — gross / creepy.
- **うるさい (urusai)** — noisy / shut up.
- **だまれ (damare)** — shut up. a command, ruder than just saying うるさい.
- **あっちいけ (atchi ike)** — go away / get lost.
- **くそ (kuso)** — crap / shit. also just "damn" when stuff goes wrong.
- **ちくしょう (chikushou)** — damn it / dammit.
- **てめえ (temee)** — "you", but super aggressive and rough. don't use this unless you're trying to get punched.
- **ふざけるな (fuzakeruna)** — cut the crap / don't mess with me. casual version: ふざけんな.
- **なめんな (namenna)** — don't underestimate me / don't mess with me. rough.
- **ばかやろう (baka yarou)** — stupid idiot / dumbass. way stronger than ばか.
- **くたばれ (kutabare)** — drop dead / go to hell. very strong.
- **やばい (yabai)** — not really an insult. "oh crap" / "insane" / "amazing" depending on tone. very casual, use everywhere.

example lines (for recognizing, not for being a jerk):

- うるさい、だまれ。 — shut up, shut up. (yes it's redundant, that's the point)
- あっちいけ、ばか。 — go away, idiot.
- ふざけんなよ。 — cut it out / quit screwing around.
- なめんなよ。 — don't underestimate me.
- くそ、まちがえた。 — crap, i messed up.
- ちくしょう、おくれた。 — damn, i'm late.

## license

GPL-3.0-or-later. see [`LICENSE`](LICENSE). you can use, study, share, and modify it; derivatives that get distributed have to stay free software too. comes with no warranty — if your messages get eaten, that's on the "no warranty" part lol.
