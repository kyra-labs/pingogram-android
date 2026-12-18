# 0052. A smooth open and close for the media viewer

- Status: accepted (owner, 2026-12-13): option (a); Q-03's springs stay
- Concerns `core:ui` (`OverlayNavigator.kt`'s `OverlayHost` and `OverlayEntry`, `SharedMedia.kt`,
  `SharedMediaViewport.kt`), `feature:media` (the viewer's first state and its photo page), `feature:chat` (what a
  bubble hands to the viewer), `docs/PERFORMANCE.md` §4 and §9, `docs/DESIGN_SYSTEM.md` §5.1 (Q-03), and the earlier
  viewer work MV-01 to MV-05 (#1469, #1473, #1475, #1477).

## Context

The owner's screen recordings (Galaxy S24 Ultra, 120 Hz) show every open and close of a photo starting with a freeze
of 60–100 ms (7–12 frames), and, on the way back, the shrinking photo drawn over the top bar, the pinned bar and the
composer before it snaps into its bubble. MV-01 to MV-05 did not change that. The owner proposed a rewrite: the viewer
opened from a conversation as an overlay inside the chat screen, the conversation kept composed under it, the photo
flying as a shared element clipped to the message list.

### How the viewer works today

- **It is already an overlay.** Since MV-01 the viewer is not a pushed screen: `MediaViewerRoute` is an overlay
  destination (`OverlayNavigator`, a `FloatingWindow`), drawn by the app-level `OverlayHost` in the app's
  `SharedTransitionLayout`. The conversation under it stays composed and started, and opening or closing the viewer
  does not compose it again. (`MediaViewerRoute.kt`'s KDoc still says "pushed above everything"; that wording is out of
  date.)
- **The way in waits.** `OverlayEntry` composes the viewer hidden first (its transition at `PreEnter`). It then waits
  one frame (`withFrameNanos`), and then for the viewer's hold to be released. `MediaViewerScreen` holds it while its
  state is `Loading`, which lasts until TDLib answers the view model's `getMessage` for the opened message. Only then
  does `started` turn true, and the transition moves in the frame after that.
- **On the way back, the conversation is put back in place.** Once the viewer has settled, the screen below is no
  longer placed (`placedUnless { hidesBelow }`, #1477), so it draws nothing. On the way back, the exit is held for a
  frame (`rememberExitReleased`) while that screen is placed again, and placing it records every view of the window
  again.
- **The clip only reaches the message area at the bubble.** The photo flies in the shared transition's overlay, above
  every screen. `viewportClip` blends the clip from a rectangle that covers the whole viewer to the conversation's
  message area as the photo nears its bubble (`lerp(all, viewport, fraction)`). Halfway there, the clip's edges are
  only halfway from the window's edges to the message area's, so the photo still draws over part of the top bar, the
  pinned bar and the composer, and the rest of the clip closes in at the end, which is the snap.
- **The springs.** The photo grows on the expressive slow spatial spring (stiffness 200, damping ratio 0.8) and
  shrinks on the default one (380, 0.8; material3 1.5.0's `ExpressiveMotionTokens`), as Q-03 decided after
  material3's full-screen search bar. The scheme's springs carry no visibility threshold, so a `Rect` animates until it
  is within Compose's default of 0.01 px of its target. The overlay's transition is idle only once its slowest
  animation is.

### Measured on the phone

Galaxy S24 Ultra, 120 Hz, main at 4bcd70eef, no accessibility service, animator scale 1. Ten openings and closings
with `tools/perfetto/media-viewer.sh`, plus `OpenMediaBenchmark`, measured 2026-12-13. The recordings and traces
stay with the owner.

| | Opening | Closing |
|---|---|---|
| Tap or back → first frame of the transform | 37–58 ms, 4–5 frames | 40–54 ms, 3 frames |
| Frame 0, main thread | 16.8 ms average, 21 ms worst: `Recomposer` up to 13.7 ms and the pager's `compose:pager:cache_window:keepAroundItems` up to 11.5 ms, composing the hidden viewer | 29.2 ms average, 37.3 ms worst: `Record View#draw()` up to 31 ms and `AndroidOwner:draw` up to 17.5 ms, the whole window recorded again |
| Frames before the transform starts | Frames 1–3: 1–7 ms each, nearly idle (waiting for the hold) | — |
| During the flight | 3–6 ms main thread, 5–11 ms RenderThread; RenderThread up to 26 ms in frames 5–6 | 3–6 ms main thread, 5–11 ms RenderThread |
| Transform length (`overlayEnter`, `overlayExit`) | about 820 ms, 98 frames | about 820 ms |

- **Thread states.** The main thread was almost always Running or Sleeping: it never waited for a CPU (R) or for the
  disk (D). The freeze is the app's own work and its own waiting, not the phone.
- **`OpenMediaBenchmark`.** No budget missed. P90–P99 are 48–61% lower than v2.5.0's baseline; P50 is 17–21%
  higher, which `compare.py` flags. Stutter is 0.86% with the baseline profile and 1.81% without.
- **The JVM frame stepping (`MediaViewerTransitionTest`) agrees.**
  - Opening: frames 0–4 compose the viewer, the overlay entry and the bubble's photo, and the transform frames
    compose nothing.
  - Closing: frame 0 recomposes `OverlayHost` and the app's navigation effects (the back stack changed).
  - Both ways: the chat list under the conversation (ADR 0049) recomposes its top bar and avatar when
    `LocalAnimationsPaused` flips.

So the 60–100 ms the owner saw is three things in a row:

1. **Opening: about 40–58 ms before anything moves.** One expensive frame composes the hidden viewer. Then the way in
   waits through about three nearly idle frames: one frame by design, then TDLib's answer to `getMessage`, then the
   recomposition that starts the transition.
2. **Closing: one frame of 29–37 ms.** The conversation is placed again under the viewer and records its whole window
   again, and the exit waits that frame by design.
3. **A long tail on both.** A move of about 1,500 px on these springs is within 1% of its end after about 0.3 s
   (closing) or 0.45 s (opening). It reaches 0.01 px only after about 0.8 s (closing) or 1.1 s (opening). The
   measured 820 ms both ways fits that tail, as the move's length depends on where the photo sits; PR 4 confirms it
   with a test that steps the transition. Either way, the photo hardly moves for the last few hundred milliseconds.
   Meanwhile the conversation's animations stay paused, the bubble stays hidden and the overlay stays drawn.

The clip is a fourth problem, separate from timing: the photo is cut to the message area only near the bubble.

## Options

### (a) Keep the app-level overlay and fix the four causes

1. **Opening starts in the frame after the tap.**
   - The bubble hands the viewer what it already holds for the opened item, so its first state is content, not
     `Loading`. That is the message's media, its sizes, its minithumbnail and the file ids, read in memory from what
     the conversation loaded, with TDLib's `getMessage` still answering later and replacing it.
   - When nothing holds the way in at its first composition, `OverlayEntry` starts the transition in that same
     composition: no `withFrameNanos` frame and no `started` frame. `PostponeOverlayEnter` stays for the entry points
     that have nothing to hand over (a link, a notification, a profile's shared media), which keep today's path.
   - The viewer's chrome (top bar, bottom bar, caption) fades in anyway, so it joins in the frame after the flight
     starts and frame 0 composes only the page.
2. **Closing doesn't record the conversation again.** While the viewer covers it, the screen below stays placed under
   a layer of alpha 0 instead of being unplaced. ADR 0049 already hides the chat list under a conversation this way:
   laid out, its drawing kept, never drawn. The way back only changes the layer's alpha, so the window's drawing is
   reused, not recorded again, and `rememberExitReleased`'s frame goes. The conversation's GIFs, video stickers and
   endless animations already stop through `LocalAnimationsPaused` (#1473); the PR checks that nothing relied on being
   unplaced to stop.
3. **The flying photo stays inside the message area while the conversation's bars can be seen.** The clip toward the
   message area follows the overlay's scrim, which covers the bars, instead of the photo's progress toward the
   bubble:
   - Closing: the scrim fades out on the fast effects spring, so from the first frames the photo is cut to the message
     area and passes under the top bar, the pinned bar and the composer, with nothing left to snap at the end.
   - Opening: the photo comes out from under the bars, and the clip opens to the whole window only as the scrim turns
     opaque over them.
   - The same rule covers swipe to close and predictive back, which drive the same transition.
4. **The transform ends when it stops moving.**
   - The bounds, clip and corner springs keep the scheme's stiffness and damping, with a visibility threshold of half
     a pixel (a hundredth for fractions). Closing ends at about 0.55 s and opening at about 0.75 s.
   - Moving the opening to the default spatial spring, as the closing does, would end it at about 0.55 s. That changes
     Q-03 for the viewer, and the owner kept Q-03 (see Decision).
   - The full-size photo would start decoding once the way in settles, with the bubble's decoded copy drawn during
     the flight, if PR 4's trace confirms that the RenderThread's 26 ms in frames 5–6 is its upload.

**Cost: four PRs**, each under 400 lines with its tests, each measured on the phone before it merges:

| PR | Change | Size | Expected |
|---|---|---|---|
| 1 | Opening: first state from the bubble, before TDLib answers; the neighbouring photos join once the way in settles (moved from 1b, as without it they arrived in the transform's first frames) | about 550 lines, about two thirds tests | 3 frames before the transform; frames −1 to 4 no worse than main's; the transform runs its full length. **Measured** 2026-12-18 (#1575, `docs/PERFORMANCE.md` §9): 3 frames in all 10 openings, frames −1 to 4 at main's level or better, `overlayEnter` 817–825 ms in every opening |
| 1b | Opening: the transition starts in the frame after the first composition | about 150 lines | tap → first transform frame within 2 frames |
| 2 | Closing: alpha 0 instead of unplaced | about 80 lines | back → first transform frame ≤ 17 ms; frame 0 ≤ 8.3 ms |
| 3 | The clip follows the scrim | about 80 lines | no frame of the photo over a bar (unit test of the clip, the owner's eye) |
| 4 | Springs settle at half a pixel; full size after the way in | about 80 lines | `overlayEnter` and `overlayExit` ≤ 600 ms |

Nothing in it adds a dependency or changes another entry point's path. A link, a notification or a profile's media
opens and closes as it does today, and gains PRs 2–4.

### (b) Move the viewer inside the chat screen

The viewer opened from a conversation would be composed by the chat screen, above its message list, with its own
`SharedTransitionLayout`. Every other entry point would keep the app-level overlay.

- **It doesn't remove any measured cause on its own.**
  - Opening still composes the viewer and still waits for its first state wherever it is hosted, so it needs (a)1
    anyway.
  - Closing re-records the conversation whenever the conversation is hidden by anything other than an alpha-0 layer,
    so it needs (a)2 anyway.
  - The viewer must still cover the whole window when open (status bar, top bar, composer), so it sits above the
    chat's bars, and the photo still needs (a)3's clip to pass under them.
- **The module rules stand in its way.** `feature:chat` cannot depend on `feature:media` (`CLAUDE.md`: feature
  modules never depend on each other). The viewer would come in through a slot provided by `app`, or move to a shared
  module.
- **It needs a second lifecycle.** Outside navigation, the viewer would need its own `ViewModelStoreOwner`,
  `SavedStateHandle` and back handling to keep what the overlay destination gives it today: reopening on the current
  item after process death, predictive back, and the pinned page and the "Show in chat" path (`MediaNavigation.kt`).
- **Tablet widths are a problem.** In list–detail (ADR 0049) the chat is a pane, so a viewer inside it would cover
  only the pane unless lifted back out to the window.
- **There would be two paths for one viewer.** The conversation's viewer and everyone else's would differ in hosting,
  back handling and tests. `OpenMediaBenchmark` measures only the first.

**Cost:** about 5–6 PRs and 1,500 lines, plus the four fixes of (a), and the MV-01 to MV-05 behaviour (the gate, the
cover, the paused animations) built again inside the chat.

## Decision

1. **(a): the viewer stays an app-level overlay.** Four PRs, in this order: the opening's hand-off from the bubble,
   the conversation hidden at alpha 0 instead of unplaced, the clip following the scrim, and springs that stop at half
   a pixel. Each is measured on the S24 Ultra with `OpenMediaBenchmark` (and `media-viewer.sh` with the gaps query)
   against the targets under Consequences before it merges.
   - It goes at the four measured causes directly, at about a fifth of (b)'s size.
   - It keeps one viewer for every entry point.
   - (b) would still need all four fixes and would add a second lifecycle for the viewer.
2. **Q-03 stays.** The photo grows on the slow spatial spring and shrinks back on the default one. On the slow
   spring with a half-pixel threshold, the opening is estimated at about 0.75 s, over the 600 ms target. If the
   opening still misses 600 ms after PR 4, its measured numbers are reported to the owner and Q-03 is weighed again
   then.

If the measures after PR 4 still show a freeze, (b) can be weighed again with those numbers.

## Consequences

- **Done when.** The opening's first transform frame comes within 2 frames of the tap, and the closing's within
  2 frames (≤ 17 ms) of back. No main-thread frame of the first 100 ms is over 8.3 ms. The photo is never drawn over
  the conversation's bars. Each transform ends within 600 ms. All of this is on the S24 Ultra at 120 Hz.
- **The opening in milliseconds** (owner 2026-12-14). Measured from the tap's input event, the opening cannot reach
  17 ms: up to 8.3 ms pass before the next vsync, and frame 0 composes the whole viewer in about 17 ms. Its goal is
  ≤ 25 ms at 120 Hz (three vsyncs), reached once frame 0 fits in 8.3 ms by composing the top bar, dialogs and centre
  controls after the transform starts, as the bottom bar already is; that is a PR after 1b.
- **Recorded in the docs.** `docs/PERFORMANCE.md` §9 records the before and after of each PR. Once the after numbers
  hold, `OpenMediaBenchmark` gets budgets for the open and close sections (it has none yet).
- **The query.** The gaps query (`media-viewer-gaps.sql`) went into `tools/perfetto/` on its own, ahead of PR 1
  (#1593), so every PR is measured the same way; #1603 made each numbered query run alone after its setup, with
  `summarize.py` or with `trace_processor`'s `-q`, which accepts one query that returns rows.
- **Smaller issues, recorded now and fixed only if the measures show them.**
  - The chat list recomposes under a conversation when `LocalAnimationsPaused` flips.
  - `OpenMediaBenchmark`'s P50 is 17–21% over v2.5.0's baseline; this is checked again after PR 4, as the long tail
    adds many cheap frames.
- **Alternatives not taken.**
  - Removing the hidden first composition for every entry point: it is still needed where the viewer has nothing to
    show until TDLib answers.
  - Leaving the conversation drawn under the viewer: #1477 removed that overdraw.
  - A shorter custom spring: the design system allows only the motion scheme's springs.
