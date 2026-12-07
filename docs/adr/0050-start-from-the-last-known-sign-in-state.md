# 0050. Start from the last known sign-in state

- Status: accepted (owner, 2026-12-05); acceptance amended and met (owner, 2026-12-07, see Results)
- Concerns `docs/PERFORMANCE.md` §2 and `docs/ROADMAP.md` v2.6.0 item 15: what the first frame of a start shows before
  TDLib has reported its sign-in state, and how the app corrects it once TDLib answers.

## Context

The splash screen holds the first frame until three things are known: the sign-in state, the Appearance settings and
the passcode lock (`MainActivityViewModel.keepSplashScreen`), or until 300 ms have passed. The settings and the lock
come from small files Pingogram reads early in the process. The sign-in state comes only from TDLib, once it has
opened its database (`tdlib.open`, about 340 ms on the owner's phone). Past 300 ms the app shows a progress screen in
its place until TDLib answers. In v2.5.0 that wait (`PG:loginKnown`) took about 220 ms of a 612 ms cold start.

Nothing on the phone outside TDLib says whether an account was signed in: the account registry
(`AccountRegistryFile`) lists account slots, not their sign-in state. So every cold start waits for TDLib before it
can decide between the chat list and Welcome, although for a signed-in user the answer is almost always the one of
the last run.

## Decision

1. **A sign-in hint per account slot.** Pingogram keeps, for each slot of the account registry, whether TDLib last
   reported that account signed in: written "signed in" when TDLib reports `Ready`, and "signed out" when it reports
   any other step after its first (`Initializing` changes nothing). It lives in a small file of `noBackupFilesDir`,
   beside the account registry and like it read in about a millisecond, never in the settings file.
   - **No backup:** neither Android's backup nor Pingogram's own backup (ADR 0039) carries it. A backup restored on
     another phone has no TDLib session, so a carried hint would start that phone on the wrong screen; without it,
     the slot has no hint and starts as a signed-out user does.
   - The demo (ADR 0034) is no account slot and has no hint: it keeps today's path.
2. **The first frame trusts a "signed in" hint.** When the active slot's hint says signed in, the main view model
   starts in the signed-in state, and the splash screen waits only for the settings and the lock. The first frame
   shows the main screens, the chat list in its loading state, while TDLib opens its database.
3. **Signed-out users keep today's path.** With no hint, or a "signed out" one, the splash screen waits for TDLib as
   it does today, then shows progress or Welcome. Welcome's buttons can act only once TDLib is ready, and a signed-out
   user's cold starts are few.
4. **TDLib's answer decides.** Once TDLib reports a step, the app follows it as today: `Ready` changes nothing on
   screen; any other step moves to the sign-in screens and replaces the back stack (`SessionNavigationEffect`).
   Requests the main screens send before `Ready` wait for it rather than fail; how each repository does that is
   checked before the code lands.
5. **No chat content outside TDLib.** The first frame shows the chat list's loading state, never chats from a copy of
   Pingogram's own. Keeping titles and message previews in a file outside TDLib's encrypted database to draw them
   earlier is ruled out.
6. **A trace marker when TDLib contradicts the hint**, so a start that showed the wrong first screen shows in a trace,
   beside the sections that time the hint: its read and the moment the view model applies it.

## Consequences

- A signed-in user's cold start shows its first frame without waiting for TDLib's database: about 150–220 ms sooner
  on the owner's phone, by the estimate behind this decision. When the chats appear is still bounded by `tdlib.open`
  and the chat list's first page.
- **Acceptance**, on the owner's phone, against the build before: time to initial display (TTID) and time to full
  display (TTFD) fall; `PG:loginKnown` ends no more than about 100 ms later. TDLib's own work does not change, but it
  shares the CPUs with the first frame, so `PG:loginKnown` can end later.
- **A wrong hint shows the wrong first screen for a moment.** A wrong "signed in" (the process ended between TDLib
  signing out and the hint being written, or TDLib's database lost) shows the chat list loading for about the length
  of `tdlib.open`, then Welcome; nothing of the account shows, as nothing is stored to show. A wrong "signed out"
  only makes that start as slow as today's.
- **Signed out remotely**, the first frame is the chat list loading, then Welcome. That is no new flash: TDLib itself
  first reports `Ready` from its database and signs out only once the server tells it, so the app shows the list
  first today too. When an earlier run already saw the sign-out, the hint says signed out and Welcome comes as today.
- **A passcode lock** does not depend on TDLib: the lock screen is the first frame, as today, with the app composed
  behind it sooner. If TDLib then reports signed out, the lock lifts and Welcome shows, as today.
- Drawing the first frame during `tdlib.open` takes CPUs TDLib would have had: `tdlib.open` waits longer for a CPU,
  and `PG:loginKnown` ends later. Nothing of Pingogram's blocks TDLib. The acceptance's bound on `PG:loginKnown`
  limits this.
- Alternatives not taken: showing the last chats from a copy kept by Pingogram (point 5); showing Welcome at once from
  a "signed out" hint (point 3); keeping the hint in the settings file, which is backed up and read later in the start.

## Results

On a Galaxy S24 Ultra, cold starts with the cache kept, medians, against the build before (`docs/PERFORMANCE.md` §2):

| Measure         | Before   | After    | Change    |
|-----------------|----------|----------|-----------|
| TTID            | 453.1 ms | 274.5 ms | −178.6 ms |
| TTFD            | 630.6 ms | 558.4 ms | −72.2 ms  |
| `PG:loginKnown` | 245.1 ms | 322.9 ms | +77.8 ms  |

- `tdlib.open` grew 55–85 ms, all of it time waiting for a CPU: Runnable went from 17 ms to 69–91 ms. TDLib's
  Running, I/O wait and sleep time, and the cores it ran on, did not change.
- Those CPUs went to the first window's draw: mostly `system_server` and `surfaceflinger`, which preempted TDLib 31–44
  times per start against 16 before, and Pingogram's own first frame.
- The owner accepted the decision on these results.
