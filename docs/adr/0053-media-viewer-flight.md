# 0053. The media viewer opens and closes as one flight

- Status: proposed (2026-12-19); nothing is built until the owner accepts it
- Replaces the unfinished part of ADR 0052 (its PRs 1b, 2, 3 and 4); 0052's measurements and its PR 1 stand
- Concerns `core:ui` (`OverlayNavigator.kt`, `transition/SharedMedia*.kt`), `feature:media` (`MediaViewerScreen.kt`,
  `MediaPage.kt`, `DismissState.kt`), `feature:chat` (what a bubble publishes), `:app`'s `MediaViewerTransitionTest`,
  `benchmark/`, `tools/perfetto/`, and, once built, `docs/DESIGN_SYSTEM.md` §5, `docs/ARCHITECTURE.md` (Navigation)
  and `docs/PERFORMANCE.md` §9

## Context

The owner decided on 2026-12-18 to rewrite the way a photo, video or GIF opens from a conversation into the viewer
and closes back into its bubble (`docs/audit/media-viewer-rewrite-notes.md`). Seven fixes worked and it still felt
laggy. What the owner asks, in short: the controls there with the photo; the chat taking touches from the first frame
of closing; nothing moving that the person did not move; nothing appearing one step after another; no masks or
offscreen layers for the corners; the photo under the conversation's bars; back on the first swipe, and predictive
back carrying the photo home under the finger; the motion scheme's springs only; one viewer for every entry point.

### Why the current design cannot get there

Today's transform is a two-sided shared element (`sharedBounds` in the app's `SharedTransitionLayout`). Each of the
owner's complaints follows from that shape, not from a bug in it:

1. **Both sides must be composed before anything moves.** The viewer is composed hidden, then the transition starts:
   3 frames (32 ms) at best. To protect the transform's frames, the bottom bar, the position, the neighbouring pages
   and the video surface wait until the way in settles (`rememberEnterSettled`), which is where "controls appear some
   time after opening" comes from.
2. **Settling takes about 820 ms.** The springs run to Compose's default 0.01 px, and everything gated on "settled"
   inherits that tail.
3. **The bubble's side moves.** The bubble's media is drawn in the transition's overlay at the moving bounds, above
   everything. What the bubble draws over its media (the time) is covered until the end, and the conversation's bars
   need a clip that is a blend, so the photo crosses them. A tap during the way out can land on the moving media
   instead of the message under the finger; this is the likely cause of "the chat sometimes doesn't take touches",
   from the code, not confirmed on the phone.
4. **The bounds move by layout.** The viewer's side is measured again at every frame's bounds, inside a lookahead
   pass, and the corners need either a mask or layers (#1610).
5. **The gesture cannot hold the photo.** A shared element follows a transition's fraction; it has no place for the
   finger's own offset.

One finding from the code: the shipped viewer grows and shrinks on the **default** spatial spring. `sharedMediaBounds`
and `sharedMediaViewerBounds` do not ask for the slow one (`screenGrowth` is false; the comment says the viewer keeps
the default "until its benchmark says otherwise"). The 820 ms measured in both directions fits that. ADR 0052 and the
handover notes describe it as growing on the slow spring; that is Q-03's text, not what 2.8 does. See decision 9.

## Research

What was checked, against the versions the build resolves (Compose 1.12.1, material3 1.5.0, activity-compose 1.13.0,
navigation-compose 2.10.2, media3 1.11.1, Coil 3.6.3). Each API below was read from the resolved artifact, not
recalled.

**Other apps on screen.** Not done: this was written without a phone at hand. The design below follows Android's published
design guidance for this exact case instead, and the first measured PR asks the owner to compare it side by side with
the phone's gallery. Open question 4 asks whether the owner wants that comparison recorded before code starts.

**Android's guidance for a shared element under predictive back**
([Predictive back design](https://developer.android.com/design/ui/mobile/guides/patterns/predictive-back)). The
surface detaches from the edge and follows the finger; it scales to 90%, shifts by at most a twentieth of the width
less 8 dp, keeps an 8 dp margin, eases the gesture's progress with a decelerate curve, absorbs a fling, and returns to
edge-to-edge when cancelled. The page says this works when the app manages the transition itself with
`PredictiveBackHandler`, and that it does not work through Navigation Compose's own transitions. That matches how the
viewer already takes back.

**Building blocks**

| Candidate | License, size, state | Verdict |
|---|---|---|
| Compose shared elements (`SharedTransitionLayout`, `sharedBounds`, `sharedElement`; [guide](https://developer.android.com/develop/ui/compose/animation/shared-elements), [customizing](https://developer.android.com/develop/ui/compose/animation/shared-elements/customize)) | Apache-2.0, already in the app. 1.12 adds `SharedContentConfig` (enable per state, alternative target bounds) and `sharedElementWithCallerManagedVisibility` | Not for the viewer: points 1 and 3–5 above are how it works, with or without the new configuration. Kept for the avatar, search and New chat transforms |
| Recorded draw layers (`GraphicsLayer.record`, `drawLayer`, `CompositingStrategy.ModulateAlpha`; `ui-graphics`) | Apache-2.0, already in the app, stable | Used: one node's drawing replayed by another without an offscreen buffer |
| Paused precomposition (`SubcomposeLayoutState.createPausedPrecomposition`, `PrecomposedSlotHandle.premeasure`; [reference](https://developer.android.com/reference/kotlin/androidx/compose/ui/layout/SubcomposeLayoutState), added in ui 1.9, no opt-in; the lazy layouts' prefetch uses it by default since [Compose 1.10](https://developer.android.com/blog/posts/whats-new-in-the-jetpack-compose-december-release)) | Apache-2.0, already in the app | Used: the viewer's screen is composed in slices that stop when a frame runs short of time |
| `PredictiveBackHandler` ([progress guide](https://developer.android.com/develop/ui/compose/system/predictive-back-progress)) | Apache-2.0, already used by the viewer | Kept; the gesture's x and y now reach the photo |
| Media3 `PlayerSurface`, `PresentationState.coverSurface`, `ContentFrame` ([guide](https://developer.android.com/media/media3/ui/compose-customization), [surface types](https://developer.android.com/media/media3/ui/surface)) | Apache-2.0, already in the app (`@UnstableApi`, as today) | `coverSurface` replaces the viewer's own first-frame tracking. The surface stays a `TextureView`: it has to shrink and be clipped with the photo on the way back, which a `SurfaceView` cannot do with rounded corners |
| Coil `placeholderMemoryCacheKey`, `MemoryCache` ([recipe](https://coil-kt.github.io/coil/recipes), [Android's shared-element note](https://developer.android.com/develop/ui/compose/animation/shared-elements/common-use-cases)) | Apache-2.0, already in the app | Kept for the page; the flight reads the bubble's decoded copy from the memory cache directly, with no request |
| [Telephoto](https://github.com/saket/telephoto) (zoomable image, sub-sampling; 0.19.0) | Apache-2.0; size not measured; maintained | Not adopted. It replaces the zoom, which is not what is slow, and it would be a new dependency for the owner to approve. Worth a separate look if very large photos need sub-sampling |

**Nothing fits as a whole**, so the flight is ours: about 600 lines in `core:ui`, built only on the APIs above. No
new dependency, nothing in `gradle/libs.versions.toml`.

## Decision

### 1. One flight, owned by the app-level host

`core:ui` gets a `MediaFlight`: the state of one photo's way between its bubble and the viewer. It holds where the
photo starts and ends (two rectangles and two sets of corners), one spring-driven progress, the scrim's alpha, and the
finger's own offset and scale. `OverlayHost` owns it and always has two cheap nodes composed: the scrim and a
**stand-in** that draws a still. Both read the flight in the draw phase and draw nothing while it is idle.

The viewer stays an overlay destination (`MediaViewerRoute`, its view model, saved state, "Show in chat", the return
from picture-in-picture): one viewer for a conversation, pinned messages, a profile's or a chat's shared media, and a
message link. `feature:chat` and `feature:media` both talk to `core:ui` only.

The viewer leaves the `SharedTransitionLayout`'s shared elements. Nothing about it is measured to moving bounds, and
no lookahead pass is involved.

### 2. The bubble never moves; it publishes an origin

A bubble's media carries `Modifier.mediaOrigin(messageId, shape, image)` (a `Modifier.Node`, as
`PublishedMediaShapeNode` is today). It publishes, without composing anything:

- its bounds, read live from its layout coordinates whenever the flight asks, so a list that scrolls during the way
  back is followed to wherever the bubble is;
- its corners, and the memory-cache key and size of the picture it shows;
- a recorded layer of what it draws **over** its media (the time, a duration, a play badge).

While the viewer shows that message, the bubble draws nothing in the media's place (a draw-phase check, no
recomposition). #1613's background around the media keeps the hole from showing the bubble's colour.

Profiles' and chat info's media grids can adopt `mediaOrigin` later with no change to the flight. Without an origin
(a link, a grid today, a bubble scrolled away), the viewer fades in and out on the effects springs with no flight.

### 3. Opening

On the tap, in the input handler:

- **Frame 0.** `flight.open(messageId)` and `navigate` run. The stand-in draws the bubble's own decoded picture
  exactly where the bubble showed it, and the bubble stops drawing it: no pixel changes. The spring starts. Nothing
  was composed, measured or decoded for it.
- **Frame 1.** The photo moves. The scrim starts fading in on the default effects spring.
- **Beside the motion.** The viewer's screen (bars, caption, position, pager) is composed in slices by a paused
  precomposition that `OverlayHost` drives: each frame it resumes until that frame's spare time is used, then stops.
  When complete it is applied, measured ahead where possible, and drawn at the scrim's current alpha, so the controls
  fade in with the scrim. Nothing waits for the flight to end. `rememberEnterSettled`, `PostponeOverlayEnter` and the
  one-frame holds go.
- **The page takes over.** The opened page's media box follows the same flight in its own draw phase (decision 5).
  Once its picture has drawn, the stand-in stops in the same frame. Same picture, same rectangle: nothing to see.
- **Neighbours and position.** For a conversation they come from the history already in memory, with the first
  state, so the pager has its list from the start and "2 of 14" is in the top bar when it first draws. The two
  neighbouring pages are composed by the pager's own prefetch, which is the same sliced mechanism. TDLib's fuller
  answer may still extend the list at its ends later.
- **The video.** The player is built and prepared off the main thread at the tap, as today. Its surface sits under
  the thumbnail and is uncovered when Media3 reports the first frame (`coverSurface`), whenever that is, not when the
  flight ends.

### 4. Closing

On back, a swipe, or the back button:

- **Frame 0.** The viewer's subtree stops taking touches, focus and screen readers in the same snapshot write that
  starts the way out; the conversation takes them from that frame. The system bars are asked back now, not after the
  photo lands (`HoldBarInsets` keeps the conversation's layout still, as since #1612). The screen below was never
  unplaced: while covered it stays laid out under a layer of alpha 0, as ADR 0049 does for the chat list, so nothing
  is recorded again. `rememberExitReleased` and `placedUnless` go.
- **The flight.** The page's media box flies from where it is (a zoomed, dragged or back-scaled photo starts from
  what shows) to the bubble's live bounds, on the default spatial spring. The scrim and the controls fade out on the
  fast effects spring.
- **What the bubble draws over its media rides on the photo.** The recorded layer from decision 2 is drawn at the
  photo's corner, scaled with it, at the opposite of the scrim's alpha. It arrives with the photo and is already
  identical to the bubble's own when they meet, so the time never pops in. On the way in it rides out the same way.
- **Landing.** When the photo first reaches its bubble, the bubble starts drawing its own media again underneath, and
  the flight switches to the stand-in showing that same decoded copy. The spring's overshoot then uncovers the same
  picture, never a colour, and the last frame of the flight and the bubble are the same pixels. The spring keeps its
  overshoot; nothing is clamped or snapped.
- **The conversation is live once uncovered.** Its paused animations resume when the scrim is gone, not when the
  spring comes to rest.

### 5. How it is drawn: no mask, no offscreen layer, no per-frame layout

A follower of the flight (the stand-in, or the page's media box) is drawn by:

- one layer that only translates and scales (no alpha, no clip), so it is a transform, not a buffer;
- a rectangle clip for the crop, so a photo cropped in its bubble uncrops as it grows;
- the corners by quadrant: the content is drawn once per distinct corner radius, each time under a whole-pixel
  rectangle clip and one rounded rectangle of a single radius. That pair is the combination #1610 measured with no
  mask upload (its setup (a)); a bubble with two radii is two or four such draws instead of a mask or three layers.
  Corners under half a pixel draw once with no clip.

The rectangles, paths and matrices are allocated once per flight and rewritten each frame.

Whether the quadrant draws are mask-free for the two-radius case is the one rendering assumption this ADR makes that
no trace has confirmed. PR 3 measures it first; if it uploads masks, the fallback is #1610's corner layers inside the
follower, with nothing else in the design changing.

### 6. Under the conversation's bars

The flight is drawn above the conversation, so "under the bars" is drawn, not layered. The follower draws in two
parts: the part inside the conversation's message area (`sharedMediaViewport`, kept) at full opacity, and the part
outside it at the scrim's alpha (whole-pixel rectangle clips; `ModulateAlpha`, so no buffer). As the scrim fades, the
bars appear over the photo and the photo's part over them fades with the viewer. There is no clip that closes in and
no moment where the photo sits on a bar and then drops behind it. The blended `viewportClip` goes.

### 7. Back, predictive back and the swipe down

`PredictiveBackHandler` stays, and back still closes on the first swipe. During the gesture the finger writes the
flight's own offset and scale, to Android's figures for a shared element: scale to 90%, shift up to a twentieth of
the window less 8 dp, an 8 dp margin, the progress eased by a decelerate curve, the scrim fading with it. Releasing
starts decision 4 from where the photo is, with the gesture's velocity. Cancelling returns on the default spatial
spring, and a new gesture takes over the return (Q-22). The swipe down writes the same offset. Before Android 14 back
is a plain close.

### 8. Low-end phones

The same motion on every phone; what changes is how much else happens beside it.

- **Nothing is decoded for the flight.** It shows the bubble's copy. The page's full size is requested at the tap on
  phones with spare cores, and once the photo looks at rest on low-RAM phones (`ActivityManager.isLowRamDevice`).
  There the full size is decoded at the window's size, and at the zoom's size only when the person zooms. Decoded
  pictures stay hardware bitmaps, so showing one uploads nothing.
- **The slices follow the display.** At 60 Hz a frame has twice the time; on a slow CPU the screen takes more slices
  and the controls arrive later in the scrim's fade, never after it.
- **Fewer draws, never a different motion.** If the low-end measurements call for it, in this order: the bubble's
  overlay stops riding the photo; the part outside the message area is cut instead of faded; two-radius corners fly
  on their larger radius until landing.
- **Animations off** (animator scale 0): no flight; the viewer shows and leaves at once, as today.

### 9. Springs

Only the motion scheme's, read from it: spatial for the flight, effects for the scrim and the controls. The flight
gives the scheme's spring a visibility threshold of half a pixel of travel (the scheme's stiffness and damping,
unchanged). No literal duration or easing anywhere; the predictive back figures above are sizes, in `core:ui`'s
tokens.

Q-03 and the 600 ms floor cannot both hold. For a 1,500 px move settling to half a pixel, the default spring (380,
0.8) takes about 0.55 s and the slow one (200, 0.8) about 0.75 s; the slow one passes 600 ms for any move over about
270 px. Both look at rest much earlier (within 1% after about 0.3 s and 0.45 s), and in this design nothing waits for
the rest.

**Proposed:** the viewer opens and closes on the default spatial spring, which is what 2.8 ships and what the owner
has been judging, and Q-03's sentence about the viewer is edited to say so. The alternative is Q-03 as written, with
the opening's rest target at 800 ms. The spring is one parameter of the flight, and the build switch below can carry
both for a same-day comparison on the phone. This is the owner's call (open question 1).

## Alternatives considered

- **Finish ADR 0052's four PRs.** They shorten each wait but keep the two-sided transform, so points 1 and 3–5 of
  the context remain: the controls would still join after a first composition, the time would still be covered, the
  finger still could not hold the photo.
- **Shared elements with 1.12's configuration, a seekable transition for back.** Removes the hold at the start at
  best. Still moves the bubble's side, still measures by layout, still needs the corner layers and the blended clip.
- **Keep the viewer's screen composed between openings.** Nothing to compose at the tap at all. It costs a standing
  tree in memory and a second way for the screen to get its state, apart from its destination. Held back: it is the
  next step if the sliced composition misses the "controls drawn" target below.
- **Compose the viewer on press, before the tap ends.** Every scroll that starts on a photo would pay for it.
- **The viewer inside the chat screen.** ADR 0052's option (b); its objections stand (module rules, panes, two
  paths).
- **A zoom library, or Navigation 3's scenes.** Neither is what is slow; both are larger changes than this one.

## Done when

All on `benchmarkRelease`, animator scale 1, no accessibility service, battery at 34 °C or less.

| Target | 120 Hz (Galaxy S24 Ultra) | 60 Hz low-end (minSdk 26 class) |
|---|---|---|
| Tap's input event → first frame in which the photo moves | within 2 frames, ≤ 25 ms | within 2 frames, ≤ 33 ms |
| Back → first frame in which the photo moves | within 2 frames, ≤ 17 ms | within 2 frames, ≤ 33 ms |
| Longest main-thread frame, first 100 ms of either | ≤ 8.3 ms | ≤ 16.7 ms |
| Longest main-thread frame, rest of the transform | ≤ 8.3 ms | ≤ 16.7 ms |
| Controls (both bars, caption, position) drawn after the tap | ≤ 50 ms | ≤ 250 ms, and before the scrim is opaque |
| The conversation takes a touch | in the frame back arrives | the same |
| Photo looks at rest (within 1% of its travel) | ≤ 300 ms | ≤ 300 ms |
| Transform at rest (`overlayEnter`, `overlayExit`) | ≤ 600 ms each (800 ms in, if Q-03 stays as written) | the same |
| Bounds-sized texture uploads and offscreen layers per transform | 0 | 0 |
| Pipeline compiles after the first opening and closing since install | 0 | 0 |
| Frames composed by the recomposer during a transform | none; the sliced composition and the pager's prefetch are the only composition, and never push a frame over its limit | the same |
| The photo over a conversation bar at full opacity; a block of colour at the landing; a page shift | never (frame-stepped test, and the owner's eye) | the same |

Against v2.8.0's release run on the S24 Ultra (`OpenMediaBenchmark`, baseline profile): `closeMediaSumMs` 828 →
≤ 600, `overlayExitSumMs` 796 → ≤ 600, frame P90 7.8 → ≤ 6.5 ms, frame P99 19.3 → ≤ 12 ms. `openMediaSumMs` (29.8 ms)
changes meaning: it will end at the first frame in which the photo moves, target ≤ 25 ms, and a new `viewerReady`
section ends when the controls and the page have drawn, target ≤ 50 ms. The two are reported side by side with the
old definition in the PR that changes them, so the comparison with 29.8 ms stays honest.

The 60 Hz column is a proposal: no low-end phone has been measured. Open question 2.

## Measurement

- **Before any viewer code** (PR 1): query 8 of `tools/perfetto/media-viewer-gaps.sql` also counts the frames the
  RenderThread draws on its own; a new `media-viewer-rt-wait.sql` reports the main thread's time in `postAndWait`,
  each `CreateGraphicsPipeline`, and each texture upload with its size, per opening and closing.
- **Each PR after it** carries a "Phone measurement request": `OpenMediaBenchmark`, `tools/perfetto/media-viewer.ps1`
  read with the gaps and rt-wait queries, the same day, alternating `main` and the PR, with a list to check by hand.
- **On the JVM**, `:app`'s `MediaViewerTransitionTest` steps the new opening and closing frame by frame: what composed
  in each frame, that the transform runs its full length, a tap in the frame of back, the photo's rectangle against
  the bars in every frame, the bubble's and the flight's rectangles equal at rest.
- **Budgets**: once the after numbers hold, `benchmark/budgets.json` gets keys for the open and close sections (the
  owner merges that file).

## Rollout

Behind a temporary build-time switch, the Gradle property `pingogram.mediaFlight` (`old`, the default, or `new`),
read into a constant in `core:ui`. No setting in the app. Both paths exist side by side from PR 3 to PR 9, so the
owner's phone can alternate them on one day from one commit. The default flips in PR 9 once the phone's numbers meet
the table; PR 10 deletes the switch and the old path.

## The PRs

Each under about 400 changed lines, with unit tests for new logic, previews for new states, goldens re-recorded only
where intended, and one changelog line for the PRs a person can notice (5 to 9). None is merged by the session.

| PR | Change | Rough size |
|---|---|---|
| 1 | Measurement: query 8 fixed, the rt-wait query, `docs/PERFORMANCE.md` §9 | 150 |
| 2 | `core:ui`: `MediaFlight`'s state and arithmetic (rectangles, crop, corner quadrants, the spring with its threshold, the landing), unit-tested, drawn nowhere | 350 |
| 3 | `core:ui`: the follower's drawing and the stand-in, the build switch, a frame-stepped test of the drawing. First phone measurement: the mask question of decision 5 | 350 |
| 4 | `core:ui` and `feature:chat`: `mediaOrigin` (bounds, corners, picture, overlay layer, the hole), published beside today's modifier under the switch | 300 |
| 5 | Opening: the host starts the flight at the tap; the scrim; the page follows and takes over; `MediaViewerTransitionTest` steps it | 400 |
| 6 | The viewer's screen composed in slices; controls, position and neighbours with the first state; the settle gates removed on the new path | 350 |
| 7 | Closing: touches at once, the screen below kept placed at alpha 0, the live target, the overlay riding, the landing, the system bars asked back at the start, the two-part draw at the bars | 400 |
| 8 | Predictive back and the swipe down write the flight's offset; cancel and commit | 300 |
| 9 | Video and GIF: `coverSurface`, the surface following the flight on the way back; the low-RAM decode rule; the default flips to `new` | 350 |
| 10 | The old path deleted (`sharedMediaBounds`, `sharedMediaViewerBounds`, the blended viewport clip, the corner layers, the enter gate and exit hold) with its tests; `docs/DESIGN_SYSTEM.md` §5 and §5.1, `docs/ARCHITECTURE.md` and `docs/PERFORMANCE.md` §9 updated | deletions mostly |

PRs 3 to 9 are stacked where one needs another, with "Depends on #N" at the top.

## Consequences

- `SharedTransitionLayout` stays around the app for the avatar, search and New chat transforms; the viewer no longer
  uses it.
- `OverlayHost` gains two always-composed draw nodes and the slicing of an overlay's first composition. Other overlay
  destinations, if any are added, get the slicing for free.
- The viewer's pager, zoom, toolbar, dialogs, sharing and view model are not rewritten; they lose their "settled"
  gates.
- A bubble publishes more than its corners. Media that the viewer does not show publishes nothing, as today.
- ADR 0052's "done when" is carried into the table above; its PRs 1b to 4 are not built.

## Open questions for the owner

1. **The spring** (decision 9): the default spatial spring both ways, as 2.8 ships, with Q-03's sentence edited; or
   Q-03 as written, slow on the way in, with the opening's rest at 800 ms instead of 600?
2. **A low-end phone**: is one available for the same runs (minSdk 26 to 28 class, 60 Hz)? Without one the 60 Hz
   column stays a proposal and only the JVM stepping covers it.
3. **The rollout**: the build-time switch as described, or replace in place with no switch?
4. **Looking at other apps**: should the owner's side record the phone's gallery and one or two messengers opening
   and closing a photo, slowed down, before PR 5, so the feel is compared against something concrete?
5. **Entry points**: search and notifications open a chat today, not the viewer. Is that still intended, or should
   either open the viewer directly as part of this work?
