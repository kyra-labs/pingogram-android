# Security policy

## Supported versions

Only the latest release on the Releases page receives fixes.

## Reporting a vulnerability

Please **do not** open a public issue for security problems.

Use GitHub's private vulnerability reporting ("Security" tab → "Report a vulnerability") on
this repository, or email the maintainer at `contact@kyralabs.dev`.

Include steps to reproduce, affected version/ABI, device and Android version, and whether the
issue involves TDLib or Pingogram's own code. We aim to acknowledge within 72 hours.

## Scope notes

- Cryptography, MTProto and secret chats are implemented by TDLib. Issues there should also be
  reported to https://github.com/tdlib/td and, for protocol matters, to Telegram's
  bug bounty program.
- Pingogram connects only to Telegram (through a proxy if you set one), straight to the other
  person's device in some one-to-one calls, and to the few other servers that
  [`PRIVACY.md`](PRIVACY.md) names, such as GitHub for updates or those of a Mini App you open. If you
  see it contact anything else, that is a critical bug: please report it.
- A Pingogram from GitHub can update itself. It installs only a file that has the size and SHA-256 its
  release names, Pingogram's package name, a higher version and the signing certificate of the app
  that is running ([ADR 0056](docs/adr/0056-in-app-updater.md)). A way around one of these checks is
  a critical bug, too.
