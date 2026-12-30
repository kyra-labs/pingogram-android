<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/logo_full_dark.svg">
  <img src="art/logo_full.svg" alt="Pingogram" width="280">
</picture>

<h3>A fast, private Telegram client for Android, in Material 3 Expressive.</h3>

<a href="https://play.google.com/store/apps/details?id=dev.kyralabs.pingogram"><img src="docs/images/google-play-badge.png" height="54" alt="Get it on Google Play"></a>
<a href="https://github.com/kyra-labs/pingogram-android/releases/latest"><img src="docs/images/github-badge.png" height="54" alt="Get it on GitHub"></a>
<a href="https://url.cloud.huawei.com/CXKdcPQ1DW"><img src="docs/images/appgallery-badge.png" height="54" alt="Explore it on AppGallery"></a>
<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/kyra-labs/pingogram-android"><img src="docs/images/obtainium-badge.png" height="54" alt="Get it on Obtainium"></a>

<sub><a href="#highlights">Highlights</a> · <a href="#screenshots">Screenshots</a> ·
<a href="#download-and-install">Download</a> · <a href="CHANGELOG.md">What's new</a> ·
<a href="docs/ROADMAP.md">Roadmap</a> · <a href="https://hosted.weblate.org/engage/pingogram/">Translate</a> · <a href="README_zh_CN.md">中文</a></sub>

<!-- Generated from the Roborazzi goldens; regenerate with tools/readme/screenshots.sh -->
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/hero-dark.webp">
  <img src="docs/screenshots/hero-light.webp" alt="Pingogram's chat list, a chat in its wallpaper's colors, a group chat in each person's color, and Settings" width="100%">
</picture>

</div>

Pingogram is an open-source Telegram client for Android, written from scratch in Kotlin and Jetpack Compose on
[TDLib](https://github.com/tdlib/td), Telegram's official client library. Sign in with your Telegram account and keep
all your chats: what changes is the app around them. No analytics, no ads, no trackers.

> [!NOTE]
> Pingogram is an independent project, **not** affiliated with Telegram. It uses Telegram's official client library
> and follows the [Telegram API Terms of Service](https://core.telegram.org/api/terms).

## Highlights

<table>
  <tr>
    <td width="50%" valign="top">
      <b>Material 3 Expressive</b><br>
      Google Sans Flex, expressive shapes, spring motion and dynamic color, in layouts that adapt from phones to
      tablets and foldables.
    </td>
    <td width="50%" valign="top">
      <b>Your wallpaper's colors</b><br>
      A chat with a wallpaper takes its colors from it, and with Chat wallpaper colors the whole app does too, in light
      and dark.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <b>Catch-up and Mentions &amp; replies</b><br>
      Catch-up takes you through your unread chats one at a time, to reply, mark as read or skip. Mentions &amp;
      replies gathers what mentions or answers you in groups.
    </td>
    <td width="50%" valign="top">
      <b>Private by design</b><br>
      Bookmarks, reminders, notes and names stay on your phone, and backups are encrypted with your password.
      <a href="PRIVACY.md">What leaves your phone</a>.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <b>Calls</b><br>
      End-to-end encrypted voice and video calls that ring like phone calls, group voice chats with video, and live
      streams.
    </td>
    <td width="50%" valign="top">
      <b>Fast on purpose</b><br>
      Start-up, scrolling and opening a chat are measured on a real phone against
      <a href="docs/PERFORMANCE.md">performance budgets</a> before every release.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <b>Mini Apps</b><br>
      <i>New in 2.7.</i> Bots' own apps open from their buttons, menus and links once you turn them on. Your
      phone number, location and files reach a bot only when you allow it.
    </td>
    <td width="50%" valign="top">
      <b>UnifiedPush</b><br>
      <i>New in 2.7.</i> Without Google's services, new messages wake Pingogram through a push app such as
      ntfy, instead of a connection kept open.
    </td>
  </tr>
</table>

<details>
<summary><b>Every feature</b></summary>

#### Chats and the chat list

- Folders as tabs that slide with your finger, pinned chats grouped at the top, unread, mention and reaction badges,
  typing and online status, drafts, the archive, swipe to archive or mark as read, and multi-select with a floating
  toolbar.
- **Catch-up** steps through your unread chats; **Mentions & replies** collects the messages that mention you or
  reply to you.
- **Unanswered** lists private chats where the other person wrote last and you haven't answered for days; **Cleanup
  suggestions** offers chats you haven't opened for months to mute, archive or leave. Neither acts on its own.
- Your own names and private notes for groups, channels, bots and people who aren't your contacts, kept on your phone.
- Stories above the chats: watch, react, share and post them, with viewers for your own and story albums on profiles.
- Search across your chats, contacts, public chats and channels, and messages, with the people you write to most.

#### Conversations

- Paged history that opens at the first unread message, formatted text, replies, forwards, link previews and
  reactions; photos and albums, videos, GIFs and video stickers that play in the chat, stickers, voice and round video
  messages, music, documents, polls, locations and contacts; a full-screen media viewer.
- Wallpapers for your account (light and dark apart) and for a single chat: photos, patterns and colors, with the
  chat in the wallpaper's colors, a blurred top bar and the message box floating over it.
- Write with formatting, silent and scheduled send, synced drafts and snippets (type `/` and a name); reply, edit,
  pin, react, forward, select, report and save; attach photos, videos, files, location, contacts and polls; record
  voice messages; emoji and sticker panel, with your emoji packs if you have Telegram Premium.
- Voice messages at 1.5× or 2× and with silences skipped; "Listen" reads posts aloud with a voice on your phone;
  "Add to calendar" and "Open in maps" for dates and addresses in a message, found on your phone.
- Groups and channels in color (each person's own hue, role labels), rich channel posts, comment threads, forum
  topics and secret chats with a self-destruct timer. Muted words collapse group messages you'd rather not see.
- Bots: command menus, inline buttons, keyboards, inline bots ("@gif cats"), Start and Mini Apps.

#### Calls and notifications

- End-to-end encrypted voice and video calls with the four emojis to compare; they ring like phone calls, on the lock
  screen too, and work with your headset, car and watch.
- Picture-in-picture, screen sharing, group voice chats with video, live streams, and group calls by link.
- Notifications per chat with reply and mark as read, settings and exceptions per kind of chat, a test notification,
  and a quiet daily digest of your unread chats, mentions and reminders.

#### Settings, privacy and your data

- Your account and profile, privacy, blocked users, active sessions, two-step verification, a passcode lock with
  fingerprint or face, and a privacy screen that blurs messages until you tap them.
- Appearance: system, light or dark theme, AMOLED black, contrast, your phone's or your chat wallpaper's colors or one
  of 14 color themes, message text size, bubble corners and a compact or detailed chat header.
- Backup & restore of what Pingogram keeps only on this phone (settings, bookmarks, reminders, keyword alerts,
  snippets, and your notes and names for chats), encrypted with your password, by hand or automatically.
- Proxies for every account, from a link or a QR code, with a speed test and a switch to a working one.
- Data and storage, language, and "Send feedback or report a bug", which prepares a report you read and share
  yourself.
- Permissions are asked only when you use what needs them, with the reason first: notifications, the microphone, the
  location you send, contacts (only if you turn on contacts sync) and the camera.

#### The rest of Android

- A floating navigation bar on phones, a navigation rail with list-detail on larger screens, edge-to-edge, predictive
  back, and layouts that hold up at 200% font size and with TalkBack.
- Telegram links (`tg://`, `t.me` and more) open in Pingogram; QR codes for login, joining and your own profile;
  sharing into Pingogram from other apps; a recent chats widget and app shortcuts.
- Sign in with your phone number (every code type), two-step verification, QR code login or a new account.

**Not yet:** games and payments. The [roadmap](docs/ROADMAP.md) lists what is left.

</details>

## Screenshots

<table>
  <tr>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/chats-dark.png">
        <img src="docs/screenshots/chats-light.png" alt="The chat list with folder tabs, pinned chats, unread counts and mentions" width="300">
      </picture>
      <br><sub>Chats and folders</sub>
    </td>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/chat-dark.png">
        <img src="docs/screenshots/chat-light.png" alt="A group chat with a pinned message, a forwarded post, a link preview and reactions, each person in their own color" width="300">
      </picture>
      <br><sub>Group chats in each person's color</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/wallpaper-chat-dark.png">
        <img src="docs/screenshots/wallpaper-chat-light.png" alt="A conversation whose bubbles, bars and composer take their colors from its warm wallpaper" width="300">
      </picture>
      <br><sub>Chats in their wallpaper's colors</sub>
    </td>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/channel-dark.png">
        <img src="docs/screenshots/channel-light.png" alt="Channel with a post, an unread divider and a group of files" width="300">
      </picture>
      <br><sub>Channels and files</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/search-dark.png">
        <img src="docs/screenshots/search-light.png" alt="Search with tabs for chats, channels, apps and contacts, and what it found in chats, contacts and messages" width="300">
      </picture>
      <br><sub>Search across chats and messages</sub>
    </td>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/appearance-dark.png">
        <img src="docs/screenshots/appearance-light.png" alt="Appearance settings: a live preview, light and dark modes, AMOLED black, color themes, contrast" width="300">
      </picture>
      <br><sub>Themes and contrast</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/contacts-dark.png">
        <img src="docs/screenshots/contacts-light.png" alt="Contacts with who is online now and alphabetical sections" width="300">
      </picture>
      <br><sub>Contacts and who's online</sub>
    </td>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/settings-dark.png">
        <img src="docs/screenshots/settings-light.png" alt="Settings: your profile, Reminders, Focus, Keyword alerts, Backup and restore, Appearance and Chats" width="300">
      </picture>
      <br><sub>Settings and your profile</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/wallpaper-dark.png">
        <img src="docs/screenshots/wallpaper-light.png" alt="The wallpaper page: a large preview of the conversation, in light or dark theme" width="300">
      </picture>
      <br><sub>Wallpapers with a live preview</sub>
    </td>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/welcome-dark.png">
        <img src="docs/screenshots/welcome-light.png" alt="Welcome screen" width="300">
      </picture>
      <br><sub>Welcome</sub>
    </td>
  </tr>
  <tr>
    <td align="center" colspan="2">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/tablet-dark.png">
        <img src="docs/screenshots/tablet-light.png" alt="Chat list and conversation side by side on a tablet" width="100%">
      </picture>
      <br><sub>Chat list and chat side by side on tablets and foldables</sub>
    </td>
  </tr>
</table>

<sub>From the app's screenshot tests, with sample data and in the brand colors; on Android 12+ the app takes its colors
from your phone's wallpaper by default. They follow your GitHub light or dark theme.</sub>

## Download and install

Pingogram needs Android 8.0 or newer and installs alongside other Telegram apps.

| Get it from | New messages while Pingogram is closed |
|---|---|
| **[Google Play](https://play.google.com/store/apps/details?id=dev.kyralabs.pingogram)**<br>For phones with Google Play services | Google's push service, as other apps use; nothing to set up |
| **[GitHub](https://github.com/kyra-labs/pingogram-android/releases/latest), plain APK**<br>Without Google's services | Settings → Notifications → **Push through UnifiedPush**, with a push app such as [ntfy](https://ntfy.sh), or **Keep connected** |
| **[GitHub](https://github.com/kyra-labs/pingogram-android/releases/latest), `-gms` APK**<br>For phones with Google Play services, outside the store | Google's push service, as other apps use; nothing to set up |
| **[AppGallery](https://url.cloud.huawei.com/CXKdcPQ1DW)**<br>For Huawei phones | The plain build: UnifiedPush or Keep connected |
| **[Obtainium](https://github.com/ImranR98/Obtainium)**<br>Updates straight from GitHub | The build its APK filter picks: `arm64-v8a\.apk$` plain, `arm64-v8a-gms\.apk$` with Google's push |

- The plain and `-gms` APKs are the same app: one replaces the other and keeps your data.
- Use `-universal.apk` unless you know your phone's ABI, and check it against `SHA256SUMS.txt`.
- A Pingogram you downloaded from GitHub yourself updates itself: it looks for a new version once a day and tells you,
  and downloads it only after a tap. In Settings → About → **Check for updates** you can check by hand or turn that off.
- AppGallery offers Pingogram in every country it serves except India.

## Translations

Pingogram is translated on [Hosted Weblate](https://hosted.weblate.org/engage/pingogram/). A language ships once 80% of
the app is translated; [docs/TRANSLATING.md](docs/TRANSLATING.md) explains how to help.

## Building

```bash
cp secrets.properties.example secrets.properties   # add your api_id / api_hash from my.telegram.org
./gradlew assembleFossDebug                        # APK in app/build/outputs/apk/foss/debug/
./gradlew check                                    # ktlint, detekt, lint, unit and screenshot tests
```

Requirements: JDK 17+, an Android SDK with platform 37 (compileSdk), Android Studio (latest stable).
`secrets.properties` is git-ignored; the build stops with a clear message if it is missing or malformed. The TDLib AAR
is downloaded from this repository's `tdlib-*` releases and checked against a pinned SHA-256
([docs/TDLIB.md](docs/TDLIB.md)).

<details>
<summary><b>Documentation</b></summary>

| Doc | Contents |
|---|---|
| [REQUIREMENTS.md](REQUIREMENTS.md) | Scope, compliance, functional & non-functional requirements |
| [docs/ROADMAP.md](docs/ROADMAP.md) | Milestones |
| [CHANGELOG.md](CHANGELOG.md) | What changed in each release |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Modules, layers, data flow |
| [docs/DESIGN_SYSTEM.md](docs/DESIGN_SYSTEM.md) | Material 3 Expressive rules |
| [docs/TDLIB.md](docs/TDLIB.md) | TDLib build and wrapper |
| [docs/PERFORMANCE.md](docs/PERFORMANCE.md) | Performance budgets and optimization rules |
| [docs/TESTING.md](docs/TESTING.md) | Test strategy |
| [docs/RELEASE.md](docs/RELEASE.md) | Versioning, signing, releases |
| [docs/OWNER_SETUP.md](docs/OWNER_SETUP.md) | Maintainer setup checklist |
| [CLAUDE.md](CLAUDE.md) | Rules for AI-assisted development |

</details>

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) and the [Code of Conduct](CODE_OF_CONDUCT.md). Commits must be signed off (DCO).
Report security issues as described in [SECURITY.md](SECURITY.md).

## Support Pingogram

Pingogram is free and has no ads of its own. If you like it, you can
[buy me a coffee](https://buymeacoffee.com/kyralabs). It doesn't unlock anything: everyone gets the same app. If you'd
like to be named here, say so in your message.

<a href="https://buymeacoffee.com/kyralabs"><img src="docs/images/buy-me-a-coffee.png" height="48" alt="Buy me a coffee"></a>

## Credits

Pingogram is built on the work of others. Thank you:

- [TDLib](https://github.com/tdlib/td), the Telegram Database Library, by Aliaksei Levin and Arseny Smirnov: Boost
  Software License 1.0.
- [NTgCalls](https://github.com/pytgcalls/ntgcalls), the call engine, by Laky-64 and the NTgCalls contributors:
  LGPL-3.0; its third-party code (WebRTC, Boost, FFmpeg, Opus and others) under the licenses in its
  [THIRD_PARTY_NOTICES](https://github.com/pytgcalls/ntgcalls/blob/master/THIRD_PARTY_NOTICES.md).
- [Google Sans Flex](https://fonts.google.com/specimen/Google+Sans+Flex), by Google: SIL Open Font License 1.1.
- [Material Symbols](https://fonts.google.com/icons), by Google: Apache License 2.0.
- [Material Color Utilities](https://github.com/material-foundation/material-color-utilities), by Google, whose
  harmonize, CAM16 and HCT code, Celebi quantizer, Score, tonal palettes and SchemeContent's dynamic colors are ported
  to Kotlin: Apache License 2.0.
- [Unicode emoji data](https://www.unicode.org/emoji/), by Unicode, Inc.: Unicode License v3.
- Every other library the app uses (Kotlin, AndroidX, Jetpack Compose, Media3 and the rest) is listed with its
  license in the app, under Settings → About → Open-source licenses, generated from the app's dependencies.
- The store badges and the coffee button: see [docs/images/CREDITS.md](docs/images/CREDITS.md).
- The translators on [Hosted Weblate](https://hosted.weblate.org/engage/pingogram/): odbsalt and Rafael (Brazilian
  Portuguese), Gamerplayhdn (Russian, in progress), and everyone else who helps there.

## License

GPL-3.0-or-later — see [LICENSE](LICENSE), with an additional permission to combine Pingogram with Google's Play
services and Firebase libraries, which the `gms` build uses for push notifications
([LICENSE-EXCEPTION.md](LICENSE-EXCEPTION.md)). The components above keep their own licenses.

"Telegram" is a trademark of Telegram FZ-LLC; Pingogram is an independent project, not affiliated with Telegram.
Google Play and the Google Play logo are trademarks of Google LLC. HUAWEI and AppGallery are trademarks of Huawei
Technologies Co., Ltd.; GitHub is a trademark of GitHub, Inc.; Google Sans Flex and Material Symbols are Google's.
