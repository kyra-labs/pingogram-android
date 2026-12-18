# Media viewer: handover notes for the rewrite

Date: 2026-12-18 · Code at `3d113e833` (`main`, before the 2.8 release) · Facts only: what was measured and learned in
December 2026 about opening and closing the media viewer from a conversation. No design for the rewrite.

The owner decided on 2026-12-18 to release 2.8 with the viewer as it is and to rewrite it from scratch in a later
release. ADR 0052 (`docs/adr/0052-media-viewer-as-an-overlay.md`) planned four fixes to the current viewer; PR 1 merged,
PRs 1b, 2, 3 and 4 were not started, and the owner paused PR 1b for the rewrite. Paths are repo-relative; `core/ui/…/`
stands for `core/ui/src/main/kotlin/dev/kyralabs/pingogram/core/ui/`, and likewise for `feature/media/…/` and
`feature/chat/…/`.

## 1. What the owner asks of it

The owner checked the combined build of #1611, #1612 and #1613 on the phone on 2026-12-18. All seven fixes in them
worked, and the viewer and the chat still felt laggy:

- the controls appear some time after opening;
- the time pill appeared some time after closing (with #1613's pill hiding, since removed);
- the chat sometimes doesn't take touches until that time pill shows.

What that asks of a viewer, by implication:

- **Controls at once.** The top bar, bottom bar and caption are there when the photo is, not after the motion ends.
- **The chat answers touches at once.** From the first frame of closing, a tap or a scroll in the conversation works.
- **Nothing moves** that the person did not move: no page shift when the system bars come back, no photo drawn over
  the bars and then dropping behind them, no snap at the end, no block of colour where the photo lands.
- **No visible stagger.** Nothing appears one step after another once the motion has ended: the controls, the
  position ("2 of 14"), the neighbouring photos, the video's first frame, the time on the bubble.

ADR 0052's "done when", set on 2026-12-13 and not met:

- the opening's first transform frame within 2 frames of the tap, the closing's within 2 frames (≤ 17 ms) of back;
- no main-thread frame of the first 100 ms over 8.3 ms;
- the photo never drawn over the conversation's bars;
- each transform ending within 600 ms;
- all on the S24 Ultra at 120 Hz. The opening in milliseconds: ≤ 25 ms from the tap's input event at 120 Hz, since
  up to 8.3 ms pass before the next vsync (owner, 2026-12-14).

Standing rules that applied and still apply: the motion scheme's springs only (`docs/DESIGN_SYSTEM.md` §5; Q-03: the
photo grows on the expressive slow spatial spring, stiffness 200, damping 0.8, and shrinks on the default spatial
one, 380, 0.8); one viewer for every entry point (a conversation, a link, a notification, a profile's media, search);
`feature:chat` can't depend on `feature:media`.

## 2. How the viewer works at the release

- **An app-level overlay.** `MediaViewerRoute` is an overlay destination (`core/ui/…/navigation/OverlayNavigator.kt`,
  a `FloatingWindow`) drawn by `OverlayHost` inside the app's `SharedTransitionLayout`. The conversation stays
  composed and started below it.
- **The way in waits.** `OverlayEntry` composes the viewer hidden (its transition at `PreEnter`), waits one frame
  (`withFrameNanos`), then for `PostponeOverlayEnter` to release (at most 500 ms), then starts the transition in the
  next frame.
- **Below the viewer.** Once it has settled, the screen below is not placed (`placedUnless { hidesBelow }`), so it
  draws nothing. On the way back, the exit waits a frame (`rememberExitReleased`) while that screen is placed again.
- **The flight.** The photo flies as a shared element (`sharedBounds`) in the transition's overlay, above every
  screen (`core/ui/…/transition/SharedMedia.kt`: `sharedMediaBounds` on the bubble, `sharedMediaViewerBounds` on the
  viewer's page). While it flies, its place in the bubble draws nothing.
- **Touches.** While the viewer is on the back stack the screen below is `Covered` and the overlay takes every touch
  (`TouchBlocker`). From the first frame of the way out the overlay reports no size (`GoingOut`) and the screen below
  is no longer covered.
- **What waits for the way in to settle** (`rememberEnterSettled()`, `feature/media/…/ui/MediaViewerScreen.kt`): the
  bottom bar (caption, toolbar), which then fades in; the pager's full list with the neighbouring pages; the position
  in the top bar and in each page's TalkBack description; and the video's player surface (the thumbnail shows until
  then). The top bar itself shows from the start.

## 3. The open path

**Before PR 1** (main at 4bcd70eef, measured 2026-12-13): the viewer asked TDLib for the opened message
(`getMessage`) even though the conversation held it. Its state stayed `Loading` until TDLib answered, and
`MediaViewerScreen` held the overlay back meanwhile (`PostponeOverlayEnter`).

| | Opening | Closing |
|---|---|---|
| Tap or back → first frame of the transform | 37–58 ms, 4–5 frames | 40–54 ms, 3 frames |
| Frame 0, main thread | 16.8 ms average, 21 ms worst: `Recomposer` up to 13.7 ms, the pager's `keepAroundItems` up to 11.5 ms (the hidden viewer composed) | 29.2 ms average, 37.3 ms worst: `Record View#draw()` up to 31 ms (the whole window recorded again as the conversation is placed again) |
| Frames before the transform | frames 1–3 at 1–7 ms each, nearly idle, waiting for the hold | — |
| During the flight | 3–6 ms main thread, 5–11 ms RenderThread, up to 26 ms in frames 5–6 | the same |
| Transform length (`overlayEnter`, `overlayExit`) | about 820 ms, 98 frames | about 820 ms |

The main thread was Running or Sleeping throughout, never waiting for a core or the disk: the wait is the app's own.

**PR 1, #1575** (merged): the viewer starts from what memory holds.

- `MessageRepository.knownMessage` returns a message a collected history holds now; `ChatMediaRepository.knownOpened`
  builds the page from it; `MediaViewerViewModel`'s first state is content, so nothing holds the overlay back. A
  message memory doesn't hold (a link, search, a notification, a rich message's media) takes TDLib's path as before.
- **The index-lag bug.** When older items came in front of the opened one, its index in the pager moved a frame before
  `pagerState.settledPage` followed. For that frame the page counted as not shown, its shared bounds were dropped
  mid-flight and the transform ended with the fades: `overlayEnter` about 359 ms instead of about 815 ms in 9 of 10
  openings (at 782646767). The same cause cut the first `OpenMediaBenchmark` iteration of each mode short on main
  (365.6 and 380.4 ms), as TDLib's search is cold after launch and answers mid-transform. The page shown is now picked
  by message id (`rememberSettledPage`).
- **The deferral.** Without it (334fa28d2), TDLib's answer with the neighbours landed in the transform's frames −2 to 1,
  composed the screen and the pager again, and the pager's cache window composed the new page in the transform's first
  frames: frame −1's main thread 13.9 ms on average against main's 5.8, one 41.2 ms frame, and "SurfaceFlinger
  Scheduling, App Resynced Jitter" from frame 0. Now the pager shows the opened item alone until the way in settles.
- **The deferral's cost.** A swipe during the opening (about 0.8 s) finds no neighbour; the position and the
  neighbours appear when the opening ends; the settle frame composes the full list, the neighbour pages and the
  bottom bar together (JVM median 28.7 ms, 25.3–37.0, against main's 28.5 for its own settle frame).

| PR 1 on the phone (2026-12-18, main at 15ae52aca before and after) | main (two runs) | PR 1 |
|---|---|---|
| Frames drawn before the transform starts | 4 (once 5) | 3 in all 10 |
| Tap → the transform's first frame (median) | 52.1 / 54.0 ms | 32.3 ms |
| `overlayEnter` cut short | 3 of 20 | none (817–825 ms) |
| Frame 1 of the opening, main thread (average) | 5.0–5.6 ms | 7.3 ms |
| Longest frame of the opening's frames −1 to 4 | 29.6 / 28.6 ms | 22.3 ms |

**Not done.** Starting the transition in the frame after the viewer's first composition (PR 1b) would take one more
frame off. ADR 0052 estimated that ≤ 25 ms also needs frame 0 under 8.3 ms, which means composing the top bar, the
dialogs and the centre controls after the transform starts. The closing's frame 0 (the conversation recorded again)
was PR 2's (keep the screen below placed under an alpha-0 layer); not done.

## 4. The RenderThread

- **Pipeline compiles.** On a Vulkan pipeline cache miss the RenderThread compiles a pipeline (`CreateGraphicsPipeline`)
  inside a draw. In the old PR 1 build's third opening, a `FillRRectOp` missed: 23.1 ms, with the CPU at 0.84–0.96 GHz.
  The old PR 1 build compiled three (5.6, 23.1, 14.0 ms), main one (20 ms). After #1610, setup (b) below compiled 11
  pipelines, all in the first opening and the first closing (5.4–16.6 ms each, holding the main thread 5.5–17.0 ms),
  setup (a) one (13.6 ms, holding the main thread 21.1 ms); main compiled 3 for (b). None came after the first opening
  and closing. A pipeline depends on how many clips of each kind a draw has (round rects, the rectangle, a mask), not
  on their sizes, so the set is bounded. Whether they come back after a force-stop was not measured.
- **Frames it draws on its own.** The RenderThread also draws frames the main thread didn't send
  (`dispatchFrameCallbacks` → `prepareAndDraw`, with a later vsync id than the main thread's), only in openings,
  starting 40–75 ms after the tap; the ripple is the likely source, not confirmed. In the PR 1 traces, main drew 106 of
  them over 10 openings. In #1610's runs the branch drew more of them than main (132 and 164 against 81 and 115),
  shorter ones (longest 5.0 and 7.7 ms). The 23.1 ms compile above was in one of them.
- **`postAndWait`.** The main thread waits in `postAndWait` while the RenderThread is busy, so RenderThread work lands
  on the main thread's frame time: in that frame it slept 38.3 ms. Over 10 openings, 113.9 ms of `postAndWait` with
  PR 1 at 782646767 against 317.9 ms on main.
- **Per frame of the way out**, the RenderThread spent about 5 ms ("Drawing", "flush commands", "dequeueBuffer") in
  November; with setup (b) before #1610, 15–20 ms per closing went into mask uploads alone (next section).

## 5. The clip masks

- **The cause.** The overlay clipped both sides of the flight with one `RoundRect` whose corners moved between the
  bubble's media corners and square (`MorphingClip`, still used for screens and buttons), cut to the conversation's
  viewport by `RoundRect.cutTo`, which squared the two corners of every edge it trimmed. On the S24 Ultra the renderer
  clips directly only to a rectangle or to a rounded rectangle with one radius on all four corners; anything else it
  draws into a mask on the CPU and uploads as a texture, every frame, once per side. A grouped bubble's media has two
  radii (`extraLarge` and `extraSmall`), and the cut trims one edge for most of a transform, so nearly every flight had
  such a clip. Seen first as pairs of "Texture upload" slices at the transform's current bounds (1070×1204 growing to
  1313×2393 and back), only during transforms, in both builds.
- **The fix, #1610** (merged): the overlay clips to a rectangle; the bubble's side keeps its own `clipCorners` (up to
  three round rects of one radius) scaled with the bounds; the viewer's side morphs its corners in three
  `graphicsLayer`s, each clipped to a round rect of one radius.
- Measured 2026-12-18 with two Saved Messages setups: (a) a photo alone in its group, one radius, under the pinned bar;
  (b) a photo in a group, two radii.

| Bounds-sized mask uploads | main | #1610 |
|---|---|---|
| (b), per opening | 37–38, about two per frame | 1–2 |
| (b), per closing | 179–182 | 12, one per size |
| (b), RenderThread per closing | 15–20 ms | 1.3–2.1 ms |
| (a), per opening / closing | 15–19 pairs / 13 | none / none |

- **Leftover uploads** for (b): each side still clips to a rectangle and up to three round rects. A follow-up (snap the
  rectangle to whole pixels, drop each corner layer once its own radius is under half a pixel) was planned; the owner
  paused it for the rewrite.

## 6. The viewport and the floating bars

- Both sides of the flight are clipped toward where the conversation shows its messages (`sharedMediaViewport` on the
  box around the message list, `core/ui/…/transition/SharedMediaViewport.kt`), blended from the whole window to that
  area as the photo nears its bubble (`viewportClip`: `lerp(all, viewport, fraction)`). Halfway, the clip's edges are
  halfway between the window's and the message area's, so the photo passes over the top bar, the pinned bar and the
  composer, and the rest closes in at the end (ADR 0052's PR 3, "the clip follows the scrim", not done).
- **#1611** (merged): the top bars (chat action bar, voice chat, pinned messages, translate, scheduled messages, welcome
  pack) float over the top of the message list in one stack, their height read in layout (`FloatingTopPadding`). The
  viewport's top was only the gap below the sheet's edge, so the photo landed on top of the pinned bar and then dropped
  behind it as the transform ended. The viewport now starts where the stack ends (`belowFloating`).
- At the bottom the viewport ends above the composer: during the flight the photo is cut there, while the bubble in
  the list (drawn under the composer) is not.

## 7. The insets under the overlay

- The viewer hides the system bars when its chrome hides (immersive). The conversation below kept laying out with the
  bars' insets at zero, lower than its normal layout; the photo's way back landed on that layout; the bars came back
  only after the viewer left the composition, and then the whole conversation moved up (the composer most visibly).
- **#1612** (merged): `OverlayHost` holds the status, navigation and caption bars' insets at their real size
  while any overlay shows, and until the bars are shown again with their animation ended (`HoldBarInsets`,
  `core/ui/…/navigation/BarInsetsHold.kt`, a listener and an insets animation callback on the activity's
  `ComposeView`). Android 11 and later only; before it the bars share their insets with the IME. The bars still come
  back after the photo lands; only the movement is gone.
- The viewer had `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`, so with hidden bars back took two swipes; it now keeps
  `BEHAVIOR_DEFAULT`.

## 8. The bubble background

- A media bubble painted its container colour under its whole shape, media included. While the photo flies its place
  draws nothing, so that colour showed: a solid rectangle in the outgoing bubble's colour once the scrim faded (0.2–0.3
  s into closing), and a strip wherever the list moved the target away from the flying photo (a scroll right after
  closing, the viewport's cut under the composer). Seen in the owner's recording on main.
- **#1613** (merged): the bubble paints its colour around the media only (`backgroundAroundMedia`,
  `feature/chat/…/ui/MediaPlacement.kt`), from where its layout places the media, read in the draw phase; an album
  paints its gaps and the small corners each item rounds off (`albumGaps`, `cellCorners`). Paid media keeps the full
  background. Edges are whole pixels, so header, media and caption meet on one pixel row at any density (tested at
  2.625×). The goldens moved only along the media's rounded outer corners.
- #1613 also hid the time pill over captionless media during the flight and faded it in as the photo landed. The owner
  felt that as lag (the time appearing late), and it was removed before merging.

## 9. The staggered steps

What appears or changes one step after another, as the owner's check felt it:

- **Opening.** The photo moves 3 frames (about 32 ms) after the tap. The top bar comes with it; the bottom bar (then
  fading in), the position, the neighbouring photos and the video's surface wait for the way in to settle, which takes
  about 820 ms: the springs carry no visibility threshold, so the bounds animate until within Compose's default 0.01 px.
  A move of about 1,500 px is within 1% of its end after about 0.45 s (opening) or 0.3 s (closing); the rest is a tail
  in which the photo hardly moves.
- **Closing.** The overlay fades out on the fast effects spring, and the photo lands on the default spatial
  spring, then the tail. The bubble's media stays empty until the overlay's transition ends. The system bars come back
  after the photo lands (§7). The conversation's endless animations stay paused until the way out ends
  (`LocalAnimationsPaused`).
- **Touches after closing.** The owner saw the chat sometimes not take touches until the time pill showed, that is
  until the way out ended. From the code, nothing holds them: the overlay reports no size from the first frame of its
  way out and the screen below is no longer covered, and `MediaViewerTransitionTest` checks a tap one frame after
  closing starts. The cause is not established.

## 10. How each was measured

- **The phone.** Galaxy S24 Ultra (SM-S928B), Android 17, 120 Hz, `benchmarkRelease`, animator scale 1, battery at
  34 °C or less, no accessibility service (Phone Link's mirroring once made Compose compute semantics every frame,
  about 16 ms over each closing). The local session runs the tools on it; the owner's recordings and traces stay with
  the owner.
- **`tools/perfetto/media-viewer.ps1`** (`media-viewer.sh`, config `media-viewer.pbtxt`): one Perfetto trace while it
  opens the photo and presses back 10 times; `media-viewer.sql` summarizes it per section (`openMedia`, `overlayEnter`,
  `closeMedia`, `overlayExit`): how many and how long, and which frames the frame timeline marked late.
- **`tools/perfetto/media-viewer-gaps.sql`**: the start of each opening and closing (tap or back → transform's first
  frame, the frames before it, each frame of the first 100 ms on both threads, and the transform's own frames aligned
  on its start, query 6b). Run with `summarize.py`, or each numbered query alone after the setup with
  `trace_processor_shell -q` (#1603). Its limits:
  - query 8 reads only the RenderThread slices inside the draws matched to the transform's frames by vsync id, so it
    misses frames the RenderThread draws on its own; it missed the 23.1 ms compile above (a fix was planned; the owner
    paused it);
  - the draws' vsync id and the frame timeline's verdict are empty before Android 12;
  - the window starts at the main thread's `deliverInputEvent`, so the time from the touch to its delivery is not in
    it.
- **`OpenMediaBenchmark`** (`benchmark/`): opens the newest photo of Saved Messages 10 times per compilation mode and
  waits for the way in and the way out to end; sections `openMedia`, `overlayEnter`, `closeMedia`, `overlayExit`. Since
  PR 1, `openMedia` ends with the frame that composed the viewer's first state, so its drop (48.6 → 27.1 ms median) is
  not a faster opening for the person. On 2026-12-13 no budget was missed; `compare.py` flagged its P50, 17–21% over
  v2.5.0's baseline, while P90–P99 were 48–61% lower.
- **Mask uploads** were counted as "Texture upload" slices of bounds size in the trace; **pipeline compiles** as
  `CreateGraphicsPipeline` slices.
- **On the JVM**: `:app`'s `MediaViewerTransitionTest` steps the opening and the closing frame by frame above a
  conversation and prints what composed in each, with the main thread's CPU time per frame (JFR with
  `-Ppingogram.jfr`); it checks that nothing composes during the transforms and that the transforms run their full
  length.
- `docs/PERFORMANCE.md` §9 ("Opening and closing media") keeps the before and after tables of each merged change.
