# Pingogram — Requirements

Version: 1.0 · Status: living document · Owner: project maintainer

## 1. Product summary

Pingogram is a third-party Telegram client for Android that follows Android's current platform
guidance and **Material 3 Expressive** as closely as possible: dynamic color, adaptive
layouts, predictive back, edge-to-edge, modern permissions and notification conventions. It uses
Telegram's official client library, **TDLib**, so chats, media, groups, channels, bots and secret
chats behave exactly like the official apps at the protocol level, while the UI is entirely ours.

**One-line pitch:** "Telegram, in Material 3 Expressive." (Owner decision 2026-10-29: Pingogram is described by
the design system it follows, Material 3 Expressive, and Android's platform guidance, never by another company's
apps or design.)

### 1.1 Goals

- G1. A native Android experience that looks and moves as Material 3 Expressive specifies.
- G2. Feature parity with the official app for everyday messaging by v1.0 (see §5).
- G3. Fast, battery-friendly, small download (≤ 53 MB arm64-v8a APK, ≤ 128 MB universal, calls and voice chats
  included; `docs/PERFORMANCE.md` §1).
- G4. Fully open source, reproducible builds, releases on GitHub (APK), later F-Droid/Play.
- G5. Privacy-respecting: no analytics, no ads, no telemetry.

### 1.2 Non-goals (for now)

- Not a fork of the official app; no MTProto implementation of our own (TDLib does that).
- No iOS, desktop, web or Wear OS targets in this repo.
- No "premium bypass", no sponsored-message hiding, no multi-account automation, no bots farm,
  nothing that breaks Telegram's API terms.
- Telegram Premium purchase flows are out of scope (Premium *features* for users who already
  have Premium are in scope where TDLib exposes them).

## 2. Naming, legal and compliance

| Item | Decision |
|---|---|
| App name | **Pingogram** |
| Repository | `pingogram-android` |
| `applicationId` | `dev.kyralabs.pingogram` (debug builds: `dev.kyralabs.pingogram.debug`) |
| Kotlin package root | `dev.kyralabs.pingogram` |
| License | **GPL-3.0-or-later** with an additional permission (GPL §7) to combine Pingogram with Google's Play services and Firebase libraries for the `gms` flavor, and with the Google Play, Google Play Billing and Huawei libraries (`LICENSE-EXCEPTION.md`, owner decisions 2026-10-21 and 2026-12-30, `docs/adr/0010-gpl-additional-permission-for-play-services.md`); TDLib is Boost 1.0 |
| Trademark | Must not use "Telegram" in name, icon, package or store title. "Pingogram — Telegram client" is acceptable as a *description*. |
| Telegram API | Each build uses the owner's `api_id`/`api_hash` from https://my.telegram.org. Never committed. |
| API Terms | https://core.telegram.org/api/terms and https://core.telegram.org/api/obtaining_api_id — binding. |
| Sponsored messages | Must be shown in channels where TDLib returns them (`getChatSponsoredMessages`), rendered as a clearly-labelled card, never stripped. |
| Contributor DCO | Commits must be signed off (`git commit -s`). |

## 3. Platform targets

| Item | Value | Rationale |
|---|---|---|
| `minSdk` | 26 (Android 8.0) | Notification channels, adaptive icons, modern APIs; ~97% coverage |
| `targetSdk` | 36 (Android 16) or the latest Play requirement | Play requires targeting recent APIs; edge-to-edge is enforced from 35 |
| `compileSdk` | 37 | Required by the libraries: Compose 1.12 (`ui`, `foundation`), material3 1.5.0-beta02 and navigation-compose 2.10.2 declare `minCompileSdk=37` in their AAR metadata (checked 2026-10-20); compiling against a newer SDK does not change runtime behaviour |
| ABIs | `arm64-v8a`, `armeabi-v7a`, `x86_64` (+ universal APK) | x86 32-bit dropped |
| 16 KB page size | Required — 64-bit TDLib native libs must be built 16 KB-aligned (NDK r28+) | Play requirement for apps targeting Android 15+ |
| Language | Kotlin 2.x, Compose compiler plugin | |
| Min Android Studio | current stable | |
| JDK | 17 (build) | AGP requirement |
| Form factors | Phones first; tablets/foldables via adaptive layouts; Chromebook OK | |

## 4. Technology stack (fixed)

- **TDLib** (pinned commit/tag, see `docs/TDLIB.md`), built in CI as an AAR with JNI bindings.
- **Jetpack Compose** with **Material 3 ≥ 1.4** (`MaterialExpressiveTheme` and the Expressive
  component set), `material3-adaptive`, `material3-adaptive-navigation-suite`, `material3-window-size-class`.
  The app must comply with the **complete** Material 3 Expressive guidance (color, typography,
  shape, motion, components, layout, states, accessibility) as specified in `docs/DESIGN_SYSTEM.md`.
- **Google Sans Flex** (variable, SIL OFL 1.1) as the only typeface, driven through its variable
  axes (`wght`, `wdth`, `opsz`, `GRAD`, `slnt`, `ROND`) per style — see `docs/DESIGN_SYSTEM.md` §3.
- **Navigation Compose** with type-safe routes (Kotlin serialization).
- **Hilt** for DI, **Coroutines/Flow** for async, **DataStore** for preferences.
- **Coil 3** for images (with TDLib file paths), **Media3/ExoPlayer** for audio/video,
  **CameraX** for in-app camera (later milestone).
- **AndroidX**: `core-splashscreen`, `activity-compose`, `lifecycle`, `work` (background
  downloads), the platform's `BiometricPrompt` for the passcode lock (Android 10+, not `androidx.biometric`:
  `docs/adr/0005-passcode-lock.md`, accepted by the owner 2026-10-21), the Android Keystore for the DB key (not the
  deprecated `security-crypto`).
- **Tooling**: Gradle version catalog, convention plugins in `build-logic/`, ktlint, detekt,
  Android Lint (fatal on error), Roborazzi screenshot tests, Turbine, MockK, JUnit 5.

## 5. Functional requirements

Requirements are tagged **[M1]…[M6]** by milestone (see `docs/ROADMAP.md`). "Must" = required
for that milestone; "Should" = do if cheap; "Later" = tracked, not scheduled.

### 5.1 Onboarding & authentication [M1]

- FR-A1 Must: Welcome screen with brand, "Start messaging", link to privacy/terms.
- FR-A2 Must: Phone number entry with country picker (ISO list + flag emoji), E.164 validation,
  Telegram's `authorizationStateWaitPhoneNumber`.
- FR-A3 Must: Code entry (SMS / Telegram app / call / fragment), auto-resend timer, paste support.
- FR-A4 Must: 2FA password (`WaitPassword`) with hint, "forgot password" flow via TDLib.
- FR-A5 Must: New-account registration (`WaitRegistration`) with first/last name, ToS acceptance.
- FR-A6 Must: QR login (`WaitOtherDeviceConfirmation`) as alternative, using Expressive shapes.
- FR-A7 Must: Email verification states (`WaitEmailAddress`, `WaitEmailCode`) handled gracefully.
- FR-A8 Must: Log out, and `AuthorizationStateClosed` / `LoggingOut` handled by resetting the graph.
- FR-A9 Must: a demo mode for the stores' reviewers, who cannot be given credentials, as every login needs a code
  Telegram sends to the account's phone (owner decision 2026-11-01, `docs/adr/0034-demo-mode-for-store-review.md`;
  it replaces the test-server sign-in, which Telegram's test servers no longer allow). In every build:
  - **Entry**: pressing and holding the Welcome screen's logo for about a second opens a dialog that opens the demo.
    Nothing on screen points to it.
  - **What it shows**: sample chats stored on the phone. A `DemoTdlibClient` answers the app's requests, with no
    network and no TDLib instance.
  - **Labels**: a "Demo" banner on every screen, and "Demo" on Settings' account card.
  - **Leaving**: "Leave demo" in Settings deletes everything it made and returns to Welcome.
  - **Kept apart**: it runs as an account graph of its own, which notifications, push, widgets, shortcuts, Direct
    Share and the accounts limit never see.
  - **Permanent**: the stores' App access instructions describe it (`docs/PLAY_STORE.md` §1).

### 5.2 Chat list [M2]

- FR-L1 Must: Main chat list from `getChats`/`updateChatPosition`, sorted by TDLib position.
- FR-L2 Must: Each row: avatar (photo or initials with M3 color roles), title, verified/scam
  badges, last message preview with sender, time, unread count, mute/pin indicators, draft marker,
  typing indicator, online dot for users.
- FR-L3 Must: Chat folders (TDLib `chatFolders`) as a secondary row of **M3 Expressive button
  group / segmented chips** below the top app bar; "All chats" first; archive entry.
- FR-L4 Must: Swipe actions (archive, mark read / unread, pin, mute, delete) with haptics. The page that sets them shows
  what each side does on a drawn chat row, which plays a pick once.
- FR-L5 Must: Pull-to-refresh is *not* needed (TDLib pushes updates) — show a subtle connection
  state pill ("Connecting…", "Updating…", "Waiting for network") in the app bar instead.
- FR-L6 Must: Search (global), in tabs swiped between: Chats, Channels, Apps (bots and mini apps), Contacts, Posts,
  Media, Downloads, Links, Files, Music and Voice, each showing everything of its kind without a query and narrowing as
  one is typed, with suggested contacts and recent searches on Chats before a query, using the M3 search bar, opened
  from the search button of the Chats tab's header (owner decisions 2026-11-06, 2026-12-13; `docs/DESIGN_SYSTEM.md`
  §6 "Global search", §13.4).
- FR-L7 Must: a "New chat" FAB (beside the floating navigation bar, or in the rail; owner decision 2026-11-06) opening a
  New chat screen with new group / new channel / new contact and the contacts, with a container transform
  (`docs/DESIGN_SYSTEM.md` §6).
- FR-L8 Should: Selection mode (long-press) with bulk actions in a **floating toolbar**: pin, mute, mark as read,
  archive, add to folder and delete. "Add to folder" (owner decision 2026-12-23), only for a user with folders, opens a
  sheet of them; a tap adds the selected chats the folder does not hold yet and ends selection, with "Undo". A folder
  that holds them all is shown as done, a full one as full; a limit is said plainly, never with a Premium offer.
- FR-L8a Should: Moving pinned chats (owner decision 2027-01-01): hold a pinned chat and move it, in one gesture, in the
  main list, each folder and the archive, each with its own order, from two pinned chats on. Let go without moving, it
  is selected (FR-L8), so a pinned chat's selection starts as the finger lifts. Nothing moves in selection mode. Screen
  readers get "Move up" and "Move down". The new order shows at once, also offline; refused, the old one comes back with
  a snackbar. A locked chat, which the list does not show, keeps its place.
- FR-L9 Should: Archived chats screen with the same list component.

### 5.3 Conversation screen [M2–M3]

- FR-C1 Must: Paginated message list (`getChatHistory`), reverse layout, jump-to-bottom FAB,
  unread divider, date headers (sticky), scroll-to-message from search/reply. Opened again in the same process,
  or after process death, a conversation shows what it showed when the user left it, scrolled as far (issue #1825);
  left at the very bottom, its newest message; with something new unread, the unread divider.
- FR-C2 Must: Message bubbles with M3 colors (`primaryContainer` outgoing, `surfaceContainerHigh`
  incoming), grouped consecutive messages with Expressive rounded shapes (no tails, `docs/DESIGN_SYSTEM.md` §4), read receipts, edited label,
  forward header, reply quote, link previews, reactions row.
- FR-C3 Must: Text with entities (bold, italic, code, pre, spoiler, links, mentions, hashtags,
  custom emoji placeholder), selectable text, copy, translate (later).
- FR-C4 Must: Photos, albums (grid), videos (inline player), GIFs/animated, stickers (static +
  animated TGS via rlottie or Lottie-compatible renderer), voice (waveform + player),
  documents, locations, contacts, polls, dice, service messages.
- FR-C5 Must: Composer: multi-line text, formatting menu, attach menu (gallery via Photo
  Picker, camera, video, file, location, contact, poll, checklist), voice record (hold), emoji & sticker panel,
  send-as (channels), silent send, schedule send, reply/edit strip, draft sync. One floating bar over the messages holds
  the strip, the attach menu, the field and all its buttons, with nothing behind it (owner decision 2026-12-24,
  `docs/DESIGN_SYSTEM.md` §6 "Composer" and "Attach menu"). While a finger holds the button to record, the button grows
  and follows the voice, the bar shows the length and the live waveform, and "Slide to cancel" and the lock show above
  the bar (owner decision 2026-12-24). A picked photo can be cropped, turned, flipped and drawn on
  before it is sent or posted to a story (owner decision 2026-12-20, `docs/adr/0054-photo-editor.md`).
  Text already typed becomes the caption of the photos, videos or files picked, and returns to the field if they are
  not sent; it is never lost, also after process death (owner decision 2026-12-24, §6 "Attach preview"). A caption
  longer than Telegram takes can't be sent, and says by how many characters; nothing is cut.
  What a text says about its link preview (removed, above the text, its size) is kept with the draft, and when the
  message is edited for as long as its link stays in the text; a secret chat gets a preview only where "Link
  previews in secret chats" allows it.
  Link preview while writing: the bar shows a strip with the preview of the text's first link (a small
  picture, the site, the title), under the reply strip. Telegram's servers make the preview, so it is
  asked for only when the first link changed and typing paused for about 500 ms, one request at a
  time, with the link alone as it will be sent (never a tracking link, never the words around it);
  never in a secret chat unless "Link previews in secret chats" allows it, never where the user may
  not add link previews, and a link is
  never logged. Nothing shows until there is an answer. The strip's close button removes the preview
  and keeps the text, until the first link changes or the field is emptied; it is kept with the draft
  and across process death. Editing a message shows its own preview, and removing it is saved even
  when the text did not change. An edit keeps what the message says about its preview only while its
  link stays the first in the text (a link named by the sender: anywhere in it).
  Slow mode: while a group's slow mode makes the user wait, the round button shows the time left in
  a ring (`m:ss`; from ten minutes up whole minutes, rounded up; "1h" from an hour on), and a tap on
  it says how often one may write and how long is left. A written text can still be scheduled from
  it: a long press, or the screen reader's action, opens "Schedule message". Nothing that sends a
  message to the chat goes out meanwhile (text, voice and video messages, stickers, GIFs, inline
  results, a bot's commands and keyboard buttons, attachments, polls, checklists, a failed message
  sent again), and a recording does not start; the wait also holds while the user's own message is
  still being sent. Writing, drafts, editing, reactions, deleting and scheduling a message stay as
  they are. Telegram counts the wait; the app never lets a message through earlier. A bot's prepared
  message is not sent to such a group either: its sheet stays and says how long to wait.
- FR-C6 Must: Message actions in a menu anchored to the lifted message (a bottom sheet with TalkBack or in short
  windows), which a tap on the message or holding it opens (owner decision 2026-12-27): reply, copy, forward, edit,
  pin, delete (for me / for all), select, report, save to downloads, react. A finger's tap or double tap in the
  empty space beside the message, at its height and at most 48 dp from it, counts as one on it, but opens no photo
  and plays no emoji's effect (owner decision 2026-12-27). The menu says when the message was sent,
  with the day and the time (owner decision 2026-12-27). The message's text can be copied, selected and quoted from
  a selection only where TDLib lets the message be saved (`can_be_saved`; owner decision 2026-12-27). There, holding
  a code block copies it whole, without the menu (a rich message's code is held like the rest of that message), and
  holding other text or a caption selects the word under the finger in the conversation itself, to copy or quote
  (owner decision 2026-12-27). Holding the empty space beside a message starts selection mode with it, and sliding
  on selects the messages the finger passes, sliding back takes them off again, the list scrolling at its ends, at
  most 100 of them (as many as can be forwarded at once); in selection mode a hold anywhere on a message does the
  same (owner decision 2026-12-27). While the actions are open, in the menu or in the bottom sheet, new messages
  neither move the conversation nor count as read, nor does a sponsored message count as viewed (owner decision
  2026-12-27). Under the bottom sheet the messages move up as far as the pressed one needs to stay in view, also
  among the pinned and the scheduled messages, and back to where they were (owner decision 2026-12-27). The
  "Message menu" setting says where the actions open: "Next to the message", at first, or "From the
  bottom", always in the bottom sheet; it counts at once in the conversation and among its pinned messages, and
  changes nothing on the page of scheduled messages, which has only the sheet (owner decision 2026-12-27). It has a
  page of its own, Settings → Chats → Messages → "Message menu", with a drawn example of each choice that shows once
  how the menu opens when it is picked (owner decision 2026-12-28). On that page the user also chooses which actions
  the menu shows (owner decision 2026-12-29): a switch for each, all on at first, kept on the phone for all accounts
  and backed up. What is switched off moves under "More", the menu's last row, which opens in place and is closed each
  time a menu opens; there is no "More" where nothing is switched off for the message, nor where nothing would be left
  above it. The reactions have a switch too: while it is off, "React" under "More" opens the reactions picker.
  Replying, deleting, sending again and what only polls and stickers offer always show, and so does unpinning among
  the pinned messages. The switches count in both menus, in the conversation and among its pinned messages, not on
  the page of scheduled messages nor in a sponsored message's own menu; what a screen reader offers on the message
  itself stays complete. While the
  menu of a message taller than the screen is open, the conversation scrolls with the
  message, and closing the menu leaves the user where they scrolled to (owner decision 2026-12-27). Forwarding, and
  sharing into several chats, checks each picked chat's slow mode when Send is tapped: while a group would refuse
  what goes (the user's wait still runs, or more than one message would go, a comment counting as one and an album
  as one), nothing is sent to anyone and the sheet says which chat and why. Where the slow mode cannot be read in
  time, it is sent and Telegram's own refusal shows on the message.
- FR-C7 Must: Reactions picker (quick row + full grid) with Expressive spring animations.
- FR-C8 Must: Chat header → profile; typing/online status; muted state; call buttons (later).
- FR-C9 Should: Threads / comments, topics in forums, pinned messages bar with cycling. A thread never read opens at its
  start, the post at the top with the first comments below it (issue #1825); one with something unread at the unread
  divider; one all read where the user left it, else at the newest comment.
- FR-C10 Should: Media viewer (fullscreen, zoom, swipe between media, share/save).
- FR-C11 Should: **Bot keyboards** (owner decision 2026-11-29, `docs/DESIGN_SYSTEM.md` §6 "Bot keyboard"). The
  bot's keyboard in effect in a chat (`chat.reply_markup_message_id`, `replyMarkupShowKeyboard`) shows in the system
  keyboard's place, with a toggle in the field to switch between the two; as tall as its rows where the bot allows it
  to be resized, put away after a tap where it is one-time, and back whenever the system keyboard goes down where the
  bot keeps it on screen. `replyMarkupRemoveKeyboard` removes it; `replyMarkupForceReply` starts a reply to its
  message once, with the bot's hint. A text button sends its text (in a group, replying to the keyboard's message).
  Buttons that share something ask first and share only what the user chose: the phone number after a question, the
  location through the attach menu's sheet and only as far as Android's permission allows, a poll through its form,
  people or a chat through a picker of what the button allows. TDLib names one keyboard per chat: in a forum topic's
  or a thread's conversation it shows only when its message is in that topic or thread, and what its buttons send
  goes there. Telegram's own behavior, so no switch; not while editing or recording.

### 5.4 Contacts, profiles, groups & channels [M3–M4]

- FR-P1 Must: Contacts list with sections, invite, add/edit contact.
- FR-P2 Must: User profile: photo carousel, bio, username, phone (if visible), shared media
  tabs, notifications toggle, block/report, start secret chat. A tap on the profile picture or on a photo of the
  carousel opens it in full screen, in the media viewer: all of the user's photos in the carousel's order, with Save and
  Share. Pulling the page down at its top shows the profile picture as wide as the page, scrolling up takes it back.
- FR-P3 Must: Group/channel info: description, members (paged), admins, links, settings
  (title, photo, permissions, admin rights, invite links, slow mode) where TDLib allows.
- FR-P4 Must: Create group / channel / supergroup, add members, leave/delete.
- FR-P5 Should: Join via link/QR, public link search, boosts (read-only).

### 5.5 Settings [M3]

- FR-S1 Must: Account (profile photo, name, username, bio, phone change), Privacy & Security
  (last seen, photo, calls, groups, blocked users, passcode lock w/ biometrics, 2FA, active
  sessions), Notifications (per-type channels, exceptions, sounds), Data & Storage (auto-download
  per network, storage usage via `getStorageStatistics`, clear cache), Chat settings (theme mode,
  color theme (`docs/adr/0016-color-themes.md`), message corner radius, font size, chat wallpaper: the theme's colors,
  or Telegram's wallpapers and patterns and the user's photos, synced to the account for light and dark theme apart,
  with dimming in dark theme and blur for photos (owner decision 2026-11-20); a chat's own wallpaper from its info
  page; both on one wallpaper page that previews the conversation and sets nothing until Apply, ADR 0041; a conversation with a photo or a fill wallpaper takes its colors from it, owner decision 2026-11-21, and so do the
  pages that belong to its chat or person: its sheets, scheduled messages and export, the profile, the info pages, owner decision 2026-12-23), Language (per-app language API), About (version, licenses, GitHub link).
- FR-S2 Must: Appearance: System / Light / Dark, a color theme (wallpaper colors on Android 12+, the brand's or
  curated Material 3 themes, `docs/adr/0016-color-themes.md`), AMOLED black option, contrast levels
  (standard/medium/high per M3), and how chats look (Chat appearance with the message text size, bubble corners, chat
  header, group bubbles, shouts and wallpaper; owner decision 2026-12-28; the header and the group bubbles are each
  chosen by a drawn picture, as the message menu is). How chats behave is on its own page, Settings → Chats (owner decision 2026-11-19):
  double-tap to react, swipe to reply, the message menu, snippets, which Enter sends, voice messages (transcription,
  raise to listen, skip silence), and the chat list's swipes and chats shown first. Below the look, "Touch vibration"
  (owner decision 2026-12-31): on by default, kept on this device and in its backup. Off, nothing vibrates under the
  finger, whether the app, Compose or a Mini App asks for it; calls and notifications go on vibrating. Turned on, the
  switch ticks once, as soon as it is on, as a sign that it works.
- FR-S2a Must: Pingogram's look (`docs/DESIGN_SYSTEM.md` §13, `docs/adr/0035-experimental-ui.md`): first an opt-in
  "Experimental UI" (owner decision 2026-11-07), the app's only look since the owner's decision of 2026-11-08, with no
  switch.

### 5.6 Notifications & background [M3]

- FR-N1 Must: Push via TDLib's long-polling in a foreground-less model (TDLib keeps a
  connection); on Android 13+ request `POST_NOTIFICATIONS` with rationale.
- FR-N2 Must: Notification channels: Private chats, Groups, Channels, Calls, Other. Private chats, groups,
  reminders and keyword alerts also vibrate while the phone's sound is on, with the phone's own pattern, and an update
  keeps what the user had set for them (`docs/adr/0058-notifications-that-vibrate.md`). Conversation
  style (`MessagingStyle`), shortcuts for top chats (direct share: [M4], owner 2026-10-21), reply/mark-read actions,
  bubbles opt-in, grouped per chat, respect mute/exceptions from TDLib.
- FR-N3 Should: FCM push support (TDLib `registerDevice` with `deviceTokenFirebaseCloudMessaging`)
  behind a build flag so F-Droid builds stay Google-free. `foss` instead offers "Push through UnifiedPush" in
  Settings → Notifications, off by default (`docs/adr/0043-unifiedpush-for-foss.md`): each account registers
  `deviceTokenWebPush` with an endpoint from a distributor app such as ntfy, and a push only wakes it to connect.
  Without a distributor the switch says why and links to ntfy on F-Droid; with several, the user picks one; when the
  distributor ends the registration, the switch turns off with a notice and nothing registers again by itself. On
  ntfy.sh it says the free tier's limit of about 250 notifications a day. Once registered, "Send test notification"
  sends one push to the account's own address, encrypted with its own key (RFC 8291), and says what came of it for the
  network the phone is on now: notifications work (back within 10 s), the server's daily limit is used up (ntfy's
  429, code 42908, with its reset), the registration is gone (404 or 410, with "Set up again"), or the distributor
  isn't delivering. Only on tap, never on a timer (§6.2).
- FR-N4 Must: Downloads/uploads continue via `WorkManager` + a foreground service with
  `dataSync` type when the app is backgrounded.

### 5.7 Calls [M5]

- FR-V1 Should: Voice calls via TDLib + libtgvoip/tgcalls (`createCall`, `acceptCall`) with
  CallKit-style full-screen notification, speaker/mute, encryption emoji.
- FR-V2 Should [M5.1]: 1:1 video calls, then group voice chats and watching live streams (`docs/adr/0019-video-and-group-calls-scope.md`); group video later.

### 5.8 Secret chats [M4]

- FR-E1 Should: Create/accept secret chat, self-destruct timer, screenshot blocking flag,
  encryption key visualization. TDLib does the crypto; UI must show the lock state clearly.

### 5.9 Polish & extras [M6]

- Stories (view), translation, saved messages tabs, message search in chat, chat export,
  widgets (Glance), App Shortcuts, Wear/auto notifications pass-through, tablet list-detail.
- Stories on profiles (owner decision 2026-11-20, `docs/audit/feature-gaps-telegram-2026.md` "Story albums"): a
  "Stories" tab on people's profiles and channels', with the chat's story albums as covers (title, count) above the
  stories it keeps on its profile as a grid with their days; a story plays the profile's stories from it, an album
  opens its own grid. Loading, "No stories yet" and an error with "Try again". No tab where a chat keeps no stories
  (bots, deleted accounts, groups). On the user's own profile, "New album" asks for a name, then for its stories; in
  the user's own album, its menu renames it, adds or removes stories (picked from the profile's or the album's) and
  deletes it after asking.
- Later, after v2.7.0 (owner decision 2026-12-02, issue #1010): **Downloads.** A page listing the files being
  downloaded and those downloaded, across chats, from TDLib's own downloads list (its calls checked in `TdApi.java`
  when built), with pause, resume, remove and a jump to the message; a folder of the user's choice for "Save to
  Downloads" through the system folder picker (Storage Access Framework); and, for that folder only, a switch that
  keeps its pictures and videos out of the gallery (a `.nomedia` file). TDLib's own files stay private to the app, so
  they need no such switch. Owner additions (2026-12-11; `docs/DESIGN_SYSTEM.md` §6 "Downloads"): the page has
  "Downloading" and "Downloaded" filters; a selection (long press, tap, "Select all") to pause, resume, remove from
  the list or delete from the phone, the confirmation saying which and the total size; "Clear downloaded" with the
  same choice; pause all and resume all; a row to Data and storage → Automatic download. The Chats tab's header shows
  a Downloads chip while a download the user started runs, its ring the total progress (owner decision 2026-12-21). In a chat, a selection with
  files offers "Save to Downloads" and, with photos or videos, "Save to gallery", one snackbar with the count; files
  not downloaded yet download first; protected content is never offered. Every download or save the user starts shows
  in the transfers notification, whose tap opens the page.

### 5.10 Beyond the official app [after v2.3.0]

Owner decision of 2026-11-17. Each works on the phone with what TDLib already gives; nothing is sent anywhere but
Telegram, nothing acts for the user, and sponsored messages are shown exactly as Telegram sends them (§2). Every
feature here can be turned off in Settings; a new behavior that changes an existing one is off by default (owner
decision 2026-11-23). Two are on by default, as Telegram's own apps behave or as they only protect the user: sending
the typing status (FR-X17) and removing tracking from links (FR-X8) (owner decision 2026-11-26).

- FR-X1 Should: **Mentions & replies.** One page, opened from the Chats tab's header (its chip, always there; owner
  decision 2026-12-21), listing the messages that mention
  the user and the replies to the user's messages, across all chats, newest first, unread first; each opens its chat
  at the message, and reading it there marks it read. Built from TDLib's mention and reply searches (check `TdApi`
  for what searches across chats and what only per chat); no new storage.
- FR-X2 Should: **Snippets.** Texts the user saves (a name and a text, up to 100), kept on the phone with the
  account's other local data, managed in Settings; in the composer, typing `/` followed by a snippet's name, or the
  composer's menu, inserts its text into the field. Inserting never sends: the user taps send. Bots' commands keep
  `/` in chats with bots, where snippets come second in the suggestions.
- FR-X3 Should: **Add to calendar, open in maps.** A message's actions offer "Add to calendar" when Android's on-device
  `TextClassifier` finds a date or time in its text, and "Open in maps" for an address; the calendar opens with the
  event filled in (`CalendarContract` insert intent) and the user saves it there. No permission, no network.
- FR-X4 Should: **Skip silence and playback speed.** Voice and round video messages can skip their silences (the
  player's own skip-silence), a switch in Settings → Chats → Voice messages beside raise to listen, remembered for the app;
  the switch stays in Settings only, as the speed chip is a single tap with no menu to hold it. While one is in the
  player, a speed chip beside its time (on a round video message, at its circle's bottom) cycles 1× → 1.5× → 2×, at
  once and remembered for the app for whatever plays next; music plays at 1×.
- FR-X5 Removed: **Channel feed.** The followed channels' posts as one timeline, shipped in v2.4.0 and removed in
  v2.8.0 (owner's review of 2026-12-08, decided 2026-12-09, `docs/ROADMAP.md`); Catch-up and Mentions & replies stay.
- FR-X6 Should: **Backup and restore of what Pingogram keeps on the phone** (`docs/adr/0039-local-backup-and-restore.md`,
  owner decisions of 2026-11-17). Settings → On this phone → Backup & restore: a folder the user picks once (Storage
  Access Framework, no permission), "Back up now" into one file encrypted with a password set at the first backup,
  and the last backup's date and size; the settings (never the passcode, locked chats or one-time hints) and each
  account's bookmarks, reminders, birthday reminders, keyword hits, snippets and notes and names on chats (never of
  secret or locked chats, never the demo). Restoring asks for the password, shows what the backup holds, replaces the settings and merges each
  account's data into the same Telegram account only; the chat list offers a restore after signing in. "Back up automatically": Off,
  Daily or Weekly (Weekly by default once a folder is picked), while charging or the battery is not low, keeping the
  newest 3 files, encrypted with the key of the last backup's password kept in the Android Keystore (never the
  password). Nothing is sent anywhere.
- FR-X7 Should: **Incognito keyboard** (owner decision 2026-11-23). Settings → Privacy and security → "Incognito
  keyboard", off by default: every text field asks the keyboard not to learn from what is typed
  (`IME_FLAG_NO_PERSONALIZED_LEARNING`), through one helper around the app; a secret chat's fields always ask. A
  keyboard may ignore the request; nothing else changes.
- FR-X8 Should: **Links without tracking parameters** (owner decision 2026-11-23). Settings → Privacy and security →
  "Remove tracking from links", on by default: links the user sends (messages, notification replies, the share sheet's
  comment) and links the user opens lose their tracking parameters: every `utm_*`, `fbclid`, `igshid`, `igsh`,
  `gclid`, `dclid`, `gbraid`, `wbraid`, `msclkid`, `yclid`, `mc_cid`, `mc_eid`, `_hsenc`, `_hsmi`, and `si` on YouTube
  and Spotify links (`LinkCleaner`). Everything else in a link stays as written; links in received messages show as
  sent. A sponsored message's link always opens exactly as Telegram sent it (§2).
- FR-X9 Should: **Adding a contact shares the phone number only when chosen** (owner decision 2026-11-23). Add
  contact (by phone number or by username) and "Add to contacts" have "Share my phone number", which starts from
  Settings → Privacy and security → Contacts → "Share my phone number with new contacts", off by default; the chat
  bar's "Add contact" follows that setting. Editing an existing contact starts with the number not shared.
- FR-X10 Should: **Folder tabs without unread counters** (owner decision 2026-11-23). Settings → Chat folders →
  Folder tabs → "Unread counters", on by default: off, the folder tabs show no unread counts, whatever they show
  (names, icons and names, or icons), and screen readers hear their names alone.
  The folder tabs' settings have a page of their own (owner decision 2026-12-28), opened by the "Folder tabs" row
  of Chat folders, whose summary is what the tabs show: a drawn chat list that follows every setting, the three
  styles, then "Edit folders button", "Show tabs at bottom", "Unread counters" and "Include muted chats". Settings
  search finds the page and opens it for each of its settings.
- FR-X11 Should: **Send silently by default** (owner decision 2026-11-23). Settings → Chats → Messages → "Send
  silently by default", off by default: on, messages sent from a chat (text, files and media, polls, checklists,
  locations, inline results, voice and round video messages) and from the share sheet go without a notification
  sound, and the send menus offer "Send with sound" in place of "Send without sound".
- FR-X12 Should: **Confirm bot commands** (owner decision 2026-11-23). Settings → Chats → Messages → "Confirm bot
  commands", off by default: on, a command picked from a bot's commands sheet or the suggestions above the composer
  asks "Send /help?" first, kept across process death; a command typed and sent as text goes as before.
- FR-X13 Should: **Undo and redo in the message box** (owner decision 2026-11-23). Settings → Chats → Messages →
  "Undo and redo", on by default: the message box's menu and its screen-reader actions offer "Undo" and "Redo" while
  its history allows them; off, they leave the menu. A keyboard's Ctrl+Z works either way.
- FR-X14 Should: **Save or unpin several messages** (owner decision 2026-11-23). The conversation's selection
  toolbar offers "Save to Downloads" where every selected message may be saved and has a file, and "Unpin" where every
  one is pinned; each acts on all of them and ends selection mode. No setting: they join the toolbar's other actions.
- FR-X15 Should: **What a double tap does** (owner decision 2026-11-23). Settings → Chats → Messages → "Double-tap
  to react": on others' messages and on the user's own, each React (the default), Reply or Nothing; the switches
  saved before read as React or Nothing. A drawn bubble above each side's choices shows what the chosen one does. A
  single tap opens the message's actions (FR-C6), once no second tap can follow (owner decision 2026-12-27) and unless
  something else on the page was touched meanwhile.
- FR-X16 Should: **Drafts** (owner decision 2026-11-23). One page, opened from a chip in the Chats tab's header
  (owner decision 2026-12-21) that shows while a chat has a draft, listing every main or archived chat with a message the user started and has
  not sent, newest draft first, as the chat list previews it (a draft that is only a reply is left out); a tap opens
  the chat with the draft in the message box, and a draft sent or cleared there leaves the page. Settings → Chats → Chat list → "Drafts shortcut", on by
  default: off, the header has no Drafts chip.
- FR-X17 Should: **Send typing status** (owner decision 2026-11-23). Settings → Privacy and security → "Send typing
  status", on by default: while on, a chat sees what the user is doing in it (typing, recording a voice or round video
  message, uploading a photo, a video, a file or a voice or round video message; a GIF shows nothing), sent again at
  most every five seconds while it lasts and ended when the message goes, the text is cleared, or the user leaves the
  conversation or its screen stops; while off, nothing is sent, not even an action's end.
- FR-X18 Should: **Birthdays** (owner decision 2026-11-23). While Telegram names contacts with a birthday these days,
  the Contacts tab shows a "Birthdays" row above the contacts, opening a page that lists them with the day and, where
  shared, the age they turn. Each offers "Send a message"; "Remind me", which only the user sets, one reminder a year
  per contact, kept on the phone and ringing on the day; and "Add to calendar", which hands a yearly event to the
  calendar app. Settings → Privacy and security → Contacts → "Birthdays", on by default: off, the row is hidden, and
  reminders already set still ring.
- FR-X19 Should: **Compact chat list** (owner decision 2026-11-23). Settings → Chats → Chat list → "Compact chat
  list", off by default: on, the chat list's rows show a 40 dp avatar on rows at least 56 dp high, so more chats fit;
  they still grow with the font size. A drawn chat list in the switch's row shows it.
- FR-X20 Should: **Notes and names on this phone** (owner decisions 2026-11-25). On the info page of a group, a
  channel or a bot, or the profile of someone who is not a contact, the user's own name for the chat (up to 64
  characters), shown wherever its title shows (chat list, conversation, search, pickers, notifications, the widget),
  with Telegram's name under it on the info page; and a private note (up to 2,000 characters). Contacts keep
  Telegram's own contact name and contact note (FR-P2), synced and with no local ones: someone who becomes a contact
  shows their contact name, and their local entry, kept and hidden, shows again if they stop being one. Both are kept
  on the phone with the account's data, never sent to Telegram, and go into backups (the same account only, never of
  secret or locked chats). Settings → Chats → "Notes and names on this phone", on by default, says which chats it is
  for: off, Telegram's names show again and what the user wrote is kept.
- FR-X21 Should: **Muted words** (owner decisions 2026-11-25). Settings → Chats → "Muted words": a switch, off by
  default, above the user's words and phrases (up to 100, each up to 64 characters), which can be added while it is
  off. While on, a message in a basic group, a supergroup or a forum topic whose text or caption has one (whole words,
  any letter case, with or without accents; within the text in scripts written without spaces, such as Chinese,
  Japanese and Thai) shows as a line, "Message from Ada · muted word · Tap to show", which shows it until the user
  leaves the chat. Never channels or private chats, never the user's own messages, never a message that mentions or
  replies to the user, never service or sponsored messages (Telegram's terms). The chat list's preview and
  notifications say "Message with a muted word" instead of its text. Nothing is deleted; a collapsed message is read
  as any message the open chat shows (owner decision 2026-11-26). The words stay on the phone, are never sent to
  Telegram, and go into backups.
- FR-X22 Should: **Unanswered** (owner decisions 2026-11-25). A chip in the Chats tab's header, as Drafts' (FR-X16; owner decision 2026-12-21),
  shown while at least one chat is unanswered, opens a page of the private chats whose last message is the other
  person's and has had no answer for a chosen number of days (Settings → Chats → "Unanswered shortcut", on by default,
  "After 1 · 2 · 3 · 7 · 14 days", 3 by default). Never bots, Saved Messages, deleted accounts, locked or archived
  chats, nor a chat whose last message is older than 30 days. Each chat has Reply (it opens with the message box
  focused) and Dismiss (it leaves the page until a newer message comes; kept on the phone for the account, not in
  backups). Nothing is ever sent by itself. The settings go into backups.
- FR-X23 Should: **Daily digest** (owner decisions 2026-11-25). Off by default (Settings → Notifications → "Daily
  digest", at 8:30 unless another time is chosen). Once a day around that time (Android may deliver it later to save
  battery), one silent notification on its own "Daily digest" channel sums up every signed-in account: how many chats
  are unread, how many mention the user and how many reminders are due that day, with up to five chat names. Locked
  chats never count, and while the passcode's "Hide content" is on it shows the counts alone. A tap opens Catch-up.
  No new permission; nothing is sent. The settings go into backups.
- FR-X24 Should: **Cleanup suggestions** (owner decisions 2026-11-25). Settings → Chats → "Cleanup suggestions" shows,
  one at a time, a chat of the main list not opened on this phone for a chosen time ("Not opened for 1 · 3 · 6 · 12
  months", 3 by default; on by default), the longest unopened first, with Mute, Archive, Leave and Not now. Leave is
  only for groups and channels the user does not own, and asks first. Never pinned chats, Saved Messages, Telegram's
  service notifications, secret or locked chats. When a chat was last opened is kept on the phone for the account,
  not in backups; until the chosen time has passed since the phone began keeping it, nothing is suggested. Nothing
  acts by itself or on several chats at once. The settings go into backups.
- FR-X25 Should: **Privacy screen** (owner decisions 2026-11-25). Privacy and security → "Privacy screen", off by
  default, and a Quick Settings tile that turns the same switch. The row's switch turns it on and off, and the row
  opens its page (owner decision 2026-12-28): the switch again, two sample messages, never the user's, that are
  covered while it is on and that a tap shows and covers again, and what it is for. Holding the tile opens this page,
  with Privacy and security below it. While it is on, a conversation's
  bubbles blur (a tonal cover below Android 12) what somebody wrote and what names a person, a place or a file:
  message text, photos and videos, polls, checklists, a contact's name and number, a place's name, address and
  coordinates, a file's name and picture, a song's title and performer, a voice or round video message's transcript, a
  round video's picture, a giveaway's channels and winners, and a game's or an invoice's title. The app's own labels,
  icons, sizes, lengths and buttons stay, and so do stickers, emoji, dice and service messages. A tap shows a message
  until it is scrolled away, and opens nothing; a voice message or a song plays, pauses and seeks at the first tap
  while its words stay hidden. Inside a conversation and in what opens from it, a message's words stay hidden
  wherever they show before the user has shown that message: the pinned messages bar (its preview and its picture),
  the strip above the message field while replying or editing, the bookmark, reminder and "Reply in another chat"
  sheets, the bookmarks page's cards (the message's words and the bookmark's note) and Saved Messages by tag. Nothing
  shows them there; labels, names and buttons stay, and their taps work. Screen readers do not hear hidden words, and
  until a message is shown, their actions, a keyboard and a mouse open no more of it than a tap does. The widgets show
  chat names without message text. It stays on until turned off. The setting goes into backups.
- FR-X26 Should: **Listen to posts** (owner decisions 2026-11-25). Settings → Chats → "Listen to messages", on by
  default, adds "Listen" to the message menu and, in a channel with unread posts, "Listen to unread posts". Android's
  text-to-speech reads them aloud in the device's language, with a voice that needs no network connection (each
  voice is checked); without one, Pingogram points to Android's text-to-speech settings to download one. A player pill
  under the top bar pauses, skips to the next post and stops, at the voice messages' speed. It stops when the chat is
  left: no background playback, no new permission. Listening does not mark posts read. The setting goes into backups.
- FR-X27 Should: **Proxies** (owner decisions 2026-11-25 and 2026-11-27, `docs/adr/0027-proxies.md`). Every account
  uses the same proxies: the first sync adds to each account what it lacks and removes nothing, then each add, edit,
  use, removal and "no proxy" reaches every account, and a new account starts with the list and the proxy in use;
  proxies are the same when their server, port, protocol and its secret or login are. Scanning a proxy's QR code opens
  its sheet. "Paste proxies" adds every proxy link in the clipboard that is not in the list, reading the clipboard
  only when tapped and connecting through none of them. "Test all" pings every proxy and sorts them by speed. "Switch
  to a working proxy", off by default: after about 15 seconds of connecting through the proxy in use, Pingogram pings
  the others and uses the quickest that answers, on every account, and says which; it never turns the proxy off by
  itself. The setting goes into backups. While a proxy is on, the Chats tab's header shows a "Proxy on" chip (owner decision
  2026-12-21), and a tap opens the Proxy page.
- FR-X28 Should: **Theme and wallpaper as one look** (owner decisions 2026-11-29,
  `docs/adr/0045-theme-and-wallpaper-as-one-look.md`). Settings → Appearance → Theme offers "Chat wallpaper colors"
  beside "Phone wallpaper colors" (Android 12+) and the basic colors; the three exclude each other, and chat wallpaper
  colors are off until picked. With them, the whole app takes ADR 0041's colors from the active account's chat
  wallpaper for the current mode (light or dark), at every contrast level, AMOLED on top; a chat's own wallpaper colors
  that chat and what belongs to it or its person (owner decision 2026-12-23, ADR 0041 §2). Without a seed (a pattern, no wallpaper, a photo whose seed is not known yet) the last basic
  color shows. The seeds are kept with the appearance settings, so the first frame has the colors, and follow the
  account in use. The choice and the seeds go into backups; an older backup restores the phone's wallpaper colors or
  the basic ones as it had them. The splash screen, the home-screen widgets and notifications' placeholder avatars keep
  the basic color.
- FR-X29 Should: **Emoji packs** (owner decisions 2026-11-29). Settings → "Stickers and
  emoji" → "Emoji packs" shows "Trending emoji" and "Archived emoji", to add sets from, then the user's custom emoji
  sets (`stickerTypeCustomEmoji`) in the account's order, which a drag changes on every device, each with "Show
  emoji", "Share link", "Archive" and "Remove" (asked first, with "Undo"); `t.me/addemoji/…` links open a set's
  sheet. Settings search finds the page. A custom emoji tapped in a message (outside a link, a mention or a hidden
  spoiler) opens its pack's sheet, from which it can be added; Settings → "Stickers and emoji" → "Open emoji packs
  from messages" turns it off (on by default, as a tap on one did nothing before; backed up; settings search finds
  it). For a Telegram Premium subscriber, the emoji panel lists the user's emoji packs after the recent emoji, and a
  tapped custom emoji goes into the text as one; others see no packs there, as Telegram lets only Premium subscribers
  send custom emoji and `TdApi` marks no pack as free.
- FR-X30 Should: **Mini Apps** (owner decision 2026-11-29, `docs/adr/0044-mini-apps.md`). Settings → Chats → "Mini
  Apps", off by default, backed up and found by settings search. Off, a Mini App's button, the bot's menu button,
  "Open app" on its profile and `t.me/bot/app` or `?startapp` links say in a snackbar that Mini Apps are off, with
  "Settings" to turn them on. On, they open the bot's website on its own screen, never in secret chats, after a dialog
  the first time for each bot on each account saying whose site it is, what Telegram gives it and where its privacy
  policy is. Payments, clipboard reads, biometry, device storage, sensors and shortcuts are refused, and nothing is
  sent for the user without a tap in Pingogram's own dialog.
- FR-X31 Should: **Holiday decorations** (owner decisions 2026-12-24 and 2026-12-25). From 24 December to 1 January,
  both days included, by the phone's date: Catch-up's "All caught up" shows a winter picture in place of its badge, with
  "Happy holidays from Pingogram" under the summary, and "Nothing to catch up on" shows the same picture. And once each
  time the app is opened, the first time the Chats tab shows its expanded header over a loaded list, about 20 small
  shapes fall through the header like snow, behind its content and never behind a text, for about 5 seconds. Opening is
  coming to the foreground: starting the app, or coming back to it after it was out of sight, from another app too; not
  a rotation, a change of theme, or the way back from another tab or a chat. A new day starts none by itself, and
  nothing of it is stored. No snow with reduced motion, while power saving turns anything off, on a phone low on memory,
  in the archive, in selection mode or behind the passcode lock. Scrolling the header, selecting a chat, opening search
  or a chat, leaving the tab or the app, or turning the decorations off ends it until the app is opened again.
  Appearance → Chat list → "Holiday decorations" turns them all off (on by default, listed all year, backed up; settings
  search finds it); off, the app looks as it does the rest of the year. The app's texts say "holidays".
- FR-X32 Should: **Effects of big emoji**. In a private chat, never a secret one, a tap on a message of one emoji
  plays its effect over the chat for both people, if TDLib has one (`clickAnimatedEmojiMessage`): once, over the
  messages and below the bars, following its message, without a sound; it ends when the message leaves the screen,
  is deleted or is edited. The other person's tap plays it if the message is on screen, and once it shows tells them
  that the user is watching, unless "Send typing status" is off (FR-X17). An effect whose file takes longer than 2
  seconds does not play. Quick taps each play one, at most three at once: a tap beyond them does nothing and is not
  sent. Without an effect, the emoji plays its own animation once more if it rests, and taps work as on any message
  (FR-C6, FR-X15), a single one opening the actions only if TDLib's answer comes within half a second of the double
  tap's wait; once an emoji has had an effect, its taps only play effects. Screen readers offer "Play effect". With
  reduced motion, or while power saving holds stickers still, no tap is sent and nothing plays; nor does anything
  while the app is locked, the window has no focus, messages are being selected, or a menu, sheet or the media
  viewer covers the chat.
- FR-X33 Should: **Which way a message is swiped to reply** (owner decision 2026-12-28). Toward the end (the default:
  to the right, and to the left in right-to-left layouts), toward the start, or off, for who goes back from the
  screen's edge and starts replies by accident. Chosen on a page of its own, Settings → Chats → Messages → "Swipe to
  reply", where a drawing shows what the choice does, and which search finds. It belongs to the device, is backed up
  with the settings, and counts at once in an open chat; a swipe the other way does nothing. Off, messages are not
  swiped at all. "Reply" in a message's menu and for screen readers, and a double tap set to Reply (FR-X15), work
  whatever is chosen.
- FR-X34 Should: **Updates in the app** for who installed Pingogram from GitHub (owner decision 2026-12-29,
  `docs/adr/0056-in-app-updater.md`). Never in an app store's build, the demo, or where an app store or another app
  such as Obtainium or F-Droid looks after updates.
  - "Check for updates" and "Update Pingogram" (below) are only in the APKs on GitHub, and not where an app store
    installed one. Where another app looks after the updates of such an APK, both open GitHub's latest release.
  - Settings → About → "Check for updates" opens the Update page: the newest version, what changed in it, and the one
    action that counts now: Download, then its progress with Cancel, then Install. "Update Pingogram" below a message
    this version cannot show opens it too. Nothing downloads before a tap, and Android asks before it installs, where it
    wants to.
  - The download goes on in the background, with a notification in "Transfers", waits for a connection and resumes where
    it stopped. Before Install shows, its size, SHA-256, package name, version and signing certificate are checked; a
    file that fails is deleted. When Android refuses to install it, Android's own installer is offered.
  - By itself Pingogram checks at most once in 24 hours, when the chat list shows, online, and never while a proxy is on;
    a switch on the page turns that off (on by default, backed up with the settings). By hand it always checks.
  - Installing waits while the user is in a call, as it closes the app. No connection, too little space, a file that
    fails the checks and a refused installation each say what to do next.

## 6. Non-functional requirements

### 6.1 Performance ("optimized Telegram")

Pingogram must be measurably faster and lighter than the official app on the same device.
Binding budgets and techniques are in `docs/PERFORMANCE.md`; headline targets:

- Cold start → chat list ≤ 1.2 s, warm start ≤ 400 ms (Macrobenchmark, Baseline + Startup Profiles shipped).
- Chat list / conversation scroll at the display's native rate (60/90/120 Hz): stutter ≤ 0.5% (frames > 16 ms
  late, `docs/adr/0042-stutter-instead-of-late-frames.md`), and for the chat list 0 frames > 32 ms; frame CPU P90
  is reported, not budgeted (`docs/adr/0051-scroll-p90-informational.md`).
- Open a cached chat ≤ 150 ms; optimistic send ≤ 50 ms.
- Memory ≤ 165 MB idle without graphics (owner 2026-12-22, `docs/adr/0055-idle-chat-list-memory-budget.md`), ≤ 250 MB
  in a 10k-message media chat; APK ≤ 53 MB arm64-v8a and
  ≤ 128 MB universal (raised from 35 MB for the call engine, owner 2026-10-22; set from the APKs with voice chats plus
  a small margin, owner 2026-10-23; raised for TDLib 1.8.70, owner 2026-11-11, `docs/adr/0038-apk-budget-for-tdlib-1-8-70.md`; raised for the
  features after v2.3.0, owner 2026-11-20, `docs/adr/0040-apk-budget-after-v2-3-0.md`).
- Background battery ≤ 1.5% / 8 h; idle data ≤ 2 MB / 24 h; no polling, no periodic jobs < 15 min.
- Compose: immutable state, keyed/contentTyped lazy lists, zero off-screen recompositions,
  animations in draw/layout phase; TDLib: suspendable, batched, prioritized, cancellable calls.

### 6.2 Security & privacy

- TDLib database encrypted with a key generated in the Android Keystore
  (`databaseEncryptionKey`); `useSecretChats = true`.
- `android:allowBackup="false"`, exclude TDLib dirs from any backup.
- Optional app passcode with biometric prompt; screen obscured in recents when enabled.
- Network only to Telegram data centers (via TDLib) and user-requested links; no third-party
  network calls (the `gms` flavor's push service, FR-N3, is the one exception; with UnifiedPush on in `foss`, the
  distributor app talks to its own server). Besides updates (below), the one call Pingogram itself makes to a server
  that isn't Telegram's is "Send test notification" (FR-N3, owner 2026-12-01): only when the user taps it, only to the
  push address the user's distributor gave, HTTPS only, off the main thread with a 10 s timeout, and nothing sent but
  the encrypted test push.
  `networkSecurityConfig` with cleartext disabled.
- Updates (FR-X34, `docs/adr/0056-in-app-updater.md`), only in the builds on GitHub: Pingogram asks `github.com` for a
  small file that names the newest version, and downloads the update from there after a tap. HTTPS only, redirects only
  to `github.com` and `*.githubusercontent.com`, no cookies, no identifiers, `User-Agent: Pingogram` alone: GitHub sees
  the IP address and nothing about the account. This connection doesn't use the user's proxy, so nothing is asked by
  itself while one is on. `PRIVACY.md` says so.
- Mini Apps (FR-X30, `docs/adr/0044-mini-apps.md` point 8), off by default: a Mini App the user opens is the bot's
  website, loaded in a WebView from the bot's servers and whatever they load (HTTPS only); it gets the profile data
  Telegram passes and sees what the user types into it; Pingogram sends it nothing else and sees nothing of it. Each
  account has its own WebView profile, deleted at logout (without profiles, a Mini App's cookies and storage are
  cleared as it closes). The WebView's statistics are opted out
  (`android.webkit.WebView.MetricsOptOut`); Safe Browsing stays on: with Play services, Android sends Google short hash
  prefixes of the addresses a Mini App loads; without them it is inactive. `PRIVACY.md` says so.
- Debug logs never contain message text, phone numbers or tokens; TDLib verbosity ≤ 2 in release. Logs and the last
  crash stay on the device; "Send feedback" redacts them into a report the user reads and shares themselves
  (`docs/TESTING_GUIDE.md`), never sent by the app.
- Contacts sync (FR-P1, `docs/adr/0011-contacts-sync.md`, approved by the owner 2026-10-21) is opt-in and off by
  default: only with it on are the names and phone numbers of the phone's contacts read (`READ_CONTACTS`) and sent to
  Telegram (its contact import), when it is turned on, when Contacts opens while it is on and on "Sync now", never in
  the background; turning it off deletes the imported numbers from Telegram.
- The camera (`CAMERA`, no camera is required to install) has four uses:
  - The QR code scanner (FR-P5, `docs/adr/0012-camerax-and-zxing-qr-scanner.md`, approved by the owner 2026-10-21),
    asked when the scanner opens, after it says why: frames are decoded on the device by ZXing and dropped, nothing
    the camera sees is kept or sent, and only the text of a Telegram link reaches TDLib. Scanning from an image uses
    the Photo Picker, without a permission.
  - Video calls (FR-V2, `docs/adr/0019-video-and-group-calls-scope.md`, approved for 1:1 video), asked when the user
    turns the camera on in a call: the video goes to the other person only, end-to-end encrypted like the call's
    audio, while the camera is on, and is not kept.
  - Round video messages (FR-C5, `docs/adr/0032-round-video-messages.md`, approved by the owner 2026-10-23), asked when
    the user first switches the microphone button to video, after it says why: the camera and the microphone run only
    while the user records, the video goes only into the message the user sends (end-to-end encrypted in secret
    chats), and is not kept.
  - Opening the camera app to take a photo for a chat (the composer's camera button, the attach menu's "Camera"), to
    record a video for it (the attach menu's "Video") or to take a photo for a new story ("Camera"), which Android
    allows only once the permission is granted, as the app declares it for the uses above (#497; owner decision
    2026-11-14). Asked when the user first taps the camera, the tap saying why; Pingogram itself sees nothing until the
    camera app hands back the photo or video, which goes only into what the user sends.

### 6.3 Accessibility (Android standards)

- All interactive elements ≥ 48 dp, `contentDescription` on icon buttons, roles set on custom
  components, TalkBack-navigable message list with merged semantics per message.
- Contrast ≥ 4.5:1 text, ≥ 3:1 for large text/icons across all three M3 contrast levels.
- Font scaling to 200% without clipping; `sp` for text, `dp` for layout; no fixed heights on text.
- Reduced-motion: respect `Settings.Global.ANIMATOR_DURATION_SCALE`; no essential info in motion only.

### 6.4 Internationalization

- English source strings; RTL layouts verified (Arabic/Hebrew); per-app language selector;
  plurals via ICU; dates via `java.time` + `DateTimeFormatter` localized; numbers via
  `NumberFormat`. Telegram's own translations (`getLanguagePackStrings`) considered later.
- Translations come from Hosted Weblate (owner decision 2026-10-22), never machine-translated into the repository; a
  language ships once it covers 80% of the strings (`docs/TRANSLATING.md`). Pseudo-locales `en-XA` and `ar-XB` in debug
  builds check long text and right to left.

### 6.5 Reliability

- Handle `FLOOD_WAIT_x` by backing off and surfacing a friendly countdown.
- Handle network loss, `updateConnectionState`, DC migration transparently.
- Crash-free sessions ≥ 99.5% on internal testers before a public release.

## 7. Android platform standards checklist

Every screen must satisfy this list before merge:

- [ ] Material 3 Expressive theme (`MaterialExpressiveTheme`), expressive `MotionScheme`, full compliance audit (`docs/DESIGN_SYSTEM.md` §12)
- [ ] Google Sans Flex type scale incl. emphasized styles; `opsz` = size; `GRAD` 0 (25 with high contrast)
- [ ] Dynamic color on Android 12+ with brand-seeded fallback; tonal palettes, not hard-coded hex
- [ ] Edge-to-edge (`enableEdgeToEdge()`), insets via `WindowInsets` / `Scaffold` content padding
- [ ] Predictive back (`android:enableOnBackInvokedCallback="true"`, `PredictiveBackHandler`
      for custom sheets/drawers)
- [ ] Adaptive: `WindowSizeClass`; list-detail on expanded width; no `Configuration` hacks
- [ ] Themed (monochrome) adaptive icon; `core-splashscreen`
- [ ] Runtime permissions with rationale: notifications, camera, mic, location, contacts; use
      Photo Picker instead of storage permission
- [ ] Foreground services declare `foregroundServiceType`
- [ ] Per-app language, large-screen keyboard/mouse support, state restoration (rotation, process death)
- [ ] Accessibility (§6.3); touch vibration through `LocalAppHaptics` alone, as `docs/DESIGN_SYSTEM.md` §5 lists it
      (`docs/adr/0057-touch-vibration.md`): no pattern, strength or `Vibrator` in a feature
- [ ] No deprecated APIs; lint `NewApi`, `UnusedResources`, `ExtraTranslation` fatal (`MissingTranslation`
      informational: a language ships at 80% translated, `docs/adr/0020-translations-on-weblate.md`)
- [ ] Performance budgets in `docs/PERFORMANCE.md` met for the screen
- [ ] Android 16 Live Updates (`ProgressStyle` notification) for long uploads/downloads where available

## 8. Release requirements

- Semantic versioning `MAJOR.MINOR.PATCH`; tag `vX.Y.Z` triggers the release workflow.
- Release artifacts: `pingogram-X.Y.Z-arm64-v8a.apk`, `-armeabi-v7a.apk`, `-x86_64.apk`,
  `-universal.apk` (`foss`), the same four with a `-gms` suffix (`gms`, push through Firebase), `SHA256SUMS.txt`,
  and the `.aab` bundles of both flavors attached as a workflow artifact.
- Signed with the owner's release keystore (GitHub secret); debug builds use a committed
  debug keystore so anyone can build.
- Changelog section auto-extracted from `CHANGELOG.md` into the GitHub Release body.
- Pre-release tags (`v0.x.y`, `-beta.N`) are marked "pre-release" on GitHub.

## 9. Acceptance criteria for v1.0

1. A new user can install the universal APK from GitHub Releases, log in with phone + code
   (+2FA), and use chats, groups, channels, media, stickers, voice messages, reactions,
   notifications and settings without touching the official app.
2. Internal audit: all §7 boxes ticked on every screen, including the M3 Expressive audit and performance budgets.
3. CI green on `main`; `./gradlew check` and Macrobenchmark thresholds pass.
4. No crashes in a 7-day dogfood with ≥ 10 testers.
5. Telegram API terms compliance reviewed by the owner and documented in the release notes.
