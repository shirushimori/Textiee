# Textiee

A private chat and calling app for Android. Messages are end-to-end encrypted on the device, calls run over WebRTC, and the backend mostly just sees ciphertext and delivery metadata.

Textiee is free software under **GPL-3.0-or-later**.

> Status: work in progress. Android only, debug APK only, and there are still rough edges. See [Known limitations](#known-limitations).

## Features

- 1:1 and group chats with text, photos, videos, audio, and other files
- End-to-end encrypted messages using Google Tink
- Encrypted local message history (AES-256-GCM via Android Keystore)
- Voice and video calls over WebRTC with mute, speaker, camera switch, and screen sharing
- Encrypted attachment uploads with server-side deletion after delivery
- Friend requests by `@username`; accepting a request opens a direct chat
- Profiles with avatar, bio, phone, social links, and public encryption key
- Pinned chats, call history, and notifications for new messages and incoming calls
- Small static download page in `site/`

## How it works

Textiee is a Kotlin/Compose Android client backed by Supabase and Clerk.

- **Authentication:** Clerk handles sign-in. The app sends the Clerk session JWT to Supabase, which is configured to trust Clerk as a third-party auth provider.
- **Backend:** Supabase provides Postgres, row-level security, and Storage. The schema and policies live in `supabase/`.
- **Encryption:** Each device generates a long-lived ECIES P-256 identity key pair with Tink and stores it through Android Keystore. The public key is published on the user's profile. For every message, the sender creates a random AES-256-GCM content key, encrypts the payload once, and wraps the content key for each conversation member with their public key.
- **Message delivery:** If a member is online, the encrypted envelope goes over a WebRTC data channel. Members who are not reached live get a temporary ciphertext row in Supabase. Once delivery is confirmed, the server row and attachment are deleted.
- **Attachments:** Files are encrypted on-device before upload to a private Supabase Storage bucket. Recipients download the ciphertext and decrypt it locally.
- **Calls and signaling:** Calls use WebRTC with SDP/ICE signaling stored briefly in Supabase. Signaling rows expire after 10 minutes.
- **Local storage:** Messages cached on-device are encrypted at rest and pruned after 7 days or 300 messages per chat.

Supabase does see metadata such as who is messaging whom, timestamps, and ciphertext sizes. It does not receive plaintext messages, plaintext attachments, or private keys.

## Tech stack

- Kotlin 2.3.21, Jetpack Compose, Material 3
- Android Gradle Plugin 9.2.1, Gradle 9.4.1
- Java 17 toolchain, min SDK 26, compile/target SDK 36
- Clerk Android SDK for authentication
- Supabase Postgres, RLS, Storage, third-party JWT auth
- WebRTC (`io.github.webrtc-sdk:android`)
- Google Tink, Android Keystore
- Ktor/OkHttp, kotlinx.serialization, Coil

## Project structure

```text
app/                 Android application
  src/main/java/     Kotlin source
  src/main/res/      Resources, including Clerk and Supabase config
supabase/
  0001_textiee_chat.sql       schema, RLS, RPCs, storage buckets
  0002_profile_socials.sql    profile socials/phone columns + avatars bucket
  README.md                   backend setup and test flow
site/                Static download page
build.sh             Builds debug APK and copies it to ~/Downloads/Textiee/
deploy-site.sh       Copies the APK into site/ and deploys to Vercel
```

## Run your own

The repo includes publishable Clerk and Supabase keys for the current dev project in:

- `app/src/main/res/values/clerk.xml`
- `app/src/main/res/values/supabase.xml`

Publishable keys are meant to be shipped in the app, but they point at that specific project. For your own deployment, create your own Clerk and Supabase projects and replace those values.

### 1. Set up Supabase

Create a Supabase project and run these files in the SQL editor, in order:

1. `supabase/0001_textiee_chat.sql`
2. `supabase/0002_profile_socials.sql`

This creates the tables, RPCs, RLS policies, the private `attachments` bucket, the public `avatars` bucket, and optional `pg_cron` cleanup.

### 2. Set up Clerk

Create a Clerk project with sign-in enabled. In Supabase, go to **Authentication → Third-party auth → Clerk** and add your Clerk domain. The app expects Clerk session tokens with the Clerk user ID in the `sub` claim.

Update the two XML files with your own publishable values:

```xml
<!-- app/src/main/res/values/clerk.xml -->
<string name="clerk_publishable_key" translatable="false">pk_test_your_key</string>
```

```xml
<!-- app/src/main/res/values/supabase.xml -->
<string name="supabase_url" translatable="false">https://your-project.supabase.co</string>
<string name="supabase_publishable_key" translatable="false">sb_publishable_your_key</string>
```

Never put a Supabase `service_role` key in the app. It does not need one.

### 3. Configure TURN/STUN

WebRTC currently uses public STUN servers and OpenRelay TURN credentials hardcoded in:

`app/src/main/java/com/textiee/app/rtc/ChatPeer.kt`

For a real deployment, replace these with your own STUN/TURN infrastructure.

### 4. Build

Requirements: JDK 17+, Android SDK platform 36, and `local.properties` pointing at your SDK (`sdk.dir=/path/to/Android/Sdk`).

```bash
./gradlew :app:assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

Or use the helper script:

```bash
./build.sh
# copies to ~/Downloads/Textiee/Textiee-chat-debug.apk
```

### 5. Test with two accounts

Install the APK on two devices, sign in with different accounts, add each other by `@username`, accept the friend request, and open the resulting chat. The full manual test flow is in [`supabase/README.md`](supabase/README.md).

### Download site

`site/index.html` is a static download page. `./deploy-site.sh` copies the debug APK from `~/Downloads/Textiee/` into `site/` and runs `npx vercel deploy --yes --prod`. Adjust or ignore it if you deploy somewhere else.

## Known limitations

- Android only; there is no iOS, web, or desktop client.
- Calls only work in direct chats, not group chats.
- No push notifications yet. The app relies on a foreground service and polling, which can affect battery life.
- The APK is a debug build; release signing is not configured.
- No automated test suite yet.
- Public STUN/TURN credentials and dev publishable keys are currently checked in.
- Group chat membership management is basic; there is no full admin/leave flow in the UI.

## Contributing

Issues and pull requests are welcome. See [`CONTRIBUTING.md`](CONTRIBUTING.md) for the short version.

## License

GPL-3.0-or-later. See [`LICENSE`](LICENSE). You can use, study, share, and modify Textiee; distributed derivatives must remain free software. Provided with no warranty.
