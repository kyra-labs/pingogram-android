# 0056. Pingogram updates itself where GitHub is its store

- Status: accepted (2026-12-29, owner decision with the drawn screens)
- Concerns `core:domain` and `core:data` (`update`), `core:notifications`, `feature:settings` (the Update page),
  `feature:chats` (the card), `:app` (binding, overlay manifest) and the release's `update.json`

## Context

Who installs Pingogram from an app store or with Obtainium gets updates. Who downloads the APK from GitHub does not:
"Check for updates" opens the release page in the browser, and nothing says that there is a new version. Many of them
stay on an old one, with its bugs.

## Decision

1. **Who gets it.** Only builds with `BuildConfig.SELF_UPDATE`, the APKs on GitHub. There, nobody whom another app
   updates: an app store, the update owner Android 14 names, or an updater such as Obtainium or F-Droid. For them
   "Check for updates" goes on opening GitHub. Never in the demo.
2. **Not in a store's build.** Google Play forbids apps that update themselves by another way than Play's, and so do
   Huawei AppGallery (review guideline 3.9) and Samsung's Galaxy Store (distribution guide 1.1.8). Each gets a build
   without the updater. The check of who installed the app stays for people who already have an older version from
   there. The flag is a constant, and the real classes are created only behind it, so R8 removes them; the permission
   and the receiver are in an overlay manifest that those builds do not have. "Check for updates" in About and "Update
   Pingogram" below a message that cannot be shown are missing there too, whoever installed the build, as both lead to
   GitHub.
3. **A small file, not GitHub's API.** Each release carries `update.json`: version, notes, and the name, size and
   SHA-256 of its eight APKs. The API allows 60 requests an hour per IP address, which many phones behind one address
   share; a release's file has no such limit. `releases/latest` never leads to a pre-release.
4. **Asked rarely, and plainly.** By itself at most once in 24 hours, when the chat list shows, never from the
   background; by hand always. The request carries no cookie, no id and no version: `User-Agent: Pingogram`. GitHub
   sees the IP address, as every website does.
5. **Not by itself behind a proxy.** Pingogram hands its proxies to TDLib alone, so the updater's own connection does
   not use them and shows the address the user hides. A check by hand still works, and the page says so.
6. **Nothing downloads before a tap**, and nothing installs before Android has asked, where Android wants to ask.
7. **What protects against a wrong file**, each enough by itself against most mistakes:
   - Only HTTPS, and redirects only to `github.com` and `*.githubusercontent.com`.
   - `update.json` is refused as a whole when anything that decides the download is not exactly as `docs/RELEASE.md`
     gives it. The app builds the address itself; the file cannot name one.
   - Before "Install" shows: size, SHA-256, package name, a higher version code, and the same signing certificate as
     the app that is running. The certificate is compared with the installed one, never with a value in the source.
   - Android checks the certificate again. A file that someone changed on GitHub does not install over Pingogram.
8. **Phones that refuse the session.** Some Xiaomi phones answer an app's install session with a failure. After any
   failure the page offers "Open the installer", which hands the same checked file to Android's installer, as an APK
   from a chat is opened.

## Consequences

- Pingogram talks to a server that is not Telegram's by itself for the first time. It can be switched off on the Update
  page, and `PRIVACY.md`, `SECURITY.md` and `REQUIREMENTS.md` §6.2 say so.
- Who installed the universal APK gets the smaller one for the phone's ABI with the first update.
- `update.json` is a promise to every version that was ever released. Keys may be added; a change to the meaning of one
  needs a new `format`, which older versions answer with "couldn't check".
- An older format has to stay published until nobody needs it, or its users have to update by hand.
- Android closes the app to replace it and forbids it to open itself again. A notification says that it is updated,
  but only after an installation that Pingogram did itself: who updated by hand or with another app knows already.
