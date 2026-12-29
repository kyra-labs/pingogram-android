# 0053. The media viewer opens and closes as one flight

- Status: accepted (2026-12-19)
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
the default "until its benchmark says otherwise"), and Q-03 in `docs/DESIGN_SYSTEM.md` §5.1 says the same. The 820 ms
measured in both directions fits that. ADR 0052 and the handover notes describe it as growing on the slow spring,
which 2.8 does not do. See decision 11.

## Research

What was checked, against the versions the build resolves (Compose 1.12.1, material3 1.5.0, activity-compose 1.13.0,
navigation-compose 2.10.2, media3 1.11.1, Coil 3.6.3). Each API below was read from the resolved artifact, not
recalled.

**Other apps on screen.** Not part of this ADR, which follows Android's published design guidance for this exact
case. The owner records the phone's gallery and one messenger in slow motion as a private reference; nothing of it is
committed or linked, and no PR waits for it.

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
| Media3 `PlayerSurface`, `PresentationState.coverSurface`, `ContentFrame` ([guide](https://developer.android.com/media/media3/ui/compose-customization), [surface types](https://developer.android.com/media/media3/ui/surface)) | Apache-2.0, already in the app (`@UnstableApi`, as today) | `PlayerSurface` used; `coverSurface` not: the viewer's own `showsFrame` stays the one source for "first frame", which the view model needs too (cancelling a stream, the streaming and download statuses). Amended 2026-12-22 (owner decision): as accepted, "`coverSurface` replaces the viewer's own first-frame tracking". The surface stays a `TextureView`: it has to shrink and be clipped with the photo on the way back, which a `SurfaceView` cannot do with rounded corners |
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

**What the stand-in draws.** Always what the bubble shows at the tap, so frame 0 changes no pixel:

| The bubble shows | The stand-in draws | The page takes over |
|---|---|---|
| Its picture, decoded | That bitmap, whole, cropped as the bubble crops it and uncropping as it grows. The origin holds the bitmap the bubble is drawing, so it is there whether or not the memory cache still has it (evicted, low RAM) | When its own picture has drawn: the same copy first (the memory cache's, or the origin's when it was evicted), the full size replacing it in place |
| Only the blurred minithumbnail (nothing downloaded or decoded yet) | The same blurred bitmap (`core:ui`'s `blurredMinithumbnail`, cached per minithumbnail), whole | The page draws that same bitmap under its picture, so the take-over is the same pixels; the picture then fades in over it on the effects spring wherever the photo is, mid-flight or at rest |
| A GIF or a video preview, playing | The bubble's poster, as for a decoded picture | As for a decoded picture; the viewer's player starts from the beginning |
| Nothing it can hand over (a picture that failed to decode) | A recording of the bubble's own drawing, at the bubble's crop of the flying rectangle | When the page has drawn anything for the picture |

Amended 2026-12-22 (owner decision): as accepted, a playing GIF or video preview flew as "the frame showing at the
tap, copied once from the bubble's surface at the bubble's size; the bubble's player stops in that frame", the
viewer's player starting "at that frame's position (an exact seek), under the still", with the poster as the
fallback "if it does not fit" the first-frame target. The poster flies: the readback is deferred, and is built only
if the owner's hand check before the default flips finds the change from the playing frame to the poster wrong.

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
  Until the screen is placed its own back handler is not in the tree, so the overlay takes system back itself from
  its first frame: it leaves, the photo flies back into its bubble, and what is left of the screen is not composed.
- **The page takes over.** The opened page's media box follows the same flight in its own draw phase (decision 5).
  Once its picture has drawn, the stand-in stops in the same frame. Same picture, same rectangle: nothing to see
  (decision 2's table, for each thing a bubble can be showing).
- **Neighbours and position.** For a conversation the neighbours come from the history already in memory, with the
  first state, so the pager has its list from the start. "2 of 14" is in the first state only where the loaded
  history holds the whole chat; otherwise it arrives with TDLib's local count, asked for without the server. The two
  neighbouring pages are composed once the media rests open, each in a frame of its own (the one after the shown
  page first), and stay composed from then on; a swipe before that composes the page it turns to. TDLib's fuller
  answer may still extend the list at its ends later.

  Amended 2026-12-22 (owner decision): as accepted, the position also came "with the first state, so the pager has
  its list from the start and "2 of 14" is in the top bar when it first draws". The loaded history gives the total
  only where it reaches both ends of the chat.


  Amended 2026-12-22 (owner decision): as accepted, "the two neighbouring pages are composed by the pager's own
  prefetch, which is the same sliced mechanism". Foundation 1.12.1 keeps the pager's cache window internal and
  creates it with its initial prefetch off, so it fills only on a scroll.
- **The video.** The player is built and prepared off the main thread at the tap, as today. Its surface sits under
  the thumbnail and is uncovered when Media3 reports the first frame (the viewer's `showsFrame`), whenever that is,
  not when the flight ends.

  Amended 2026-12-22 (owner decision): as accepted, "uncovered when Media3 reports the first frame
  (`coverSurface`)". `showsFrame` stays the one source for the first frame.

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

- a translation and a scale on the canvas it already draws on (no layer of its own, no alpha, no clip), so it is a
  transform, not a buffer, and not even a display list;
- a rectangle clip for the crop, so a photo cropped in its bubble uncrops as it grows;
- the corners by quadrant: the content is drawn once per distinct corner radius, each time under a whole-pixel
  rectangle clip and one rounded rectangle of a single radius. That pair is the combination #1610 measured with no
  mask upload (its setup (a)); a bubble with two radii is two or four such draws instead of a mask or three layers.
  Corners under half a pixel draw once with no clip.

The follower's rectangles, corner parts, bands and path are allocated once and rewritten each frame. An end (the
bubble's media, the viewer's page) builds its rectangles again only when its bounds, picture or shape change, so a
flight between two ends that stay where they are allocates nothing per frame; an end the finger holds is built again
as the finger moves.

The quadrant draws are mask-free for the two-radius case: the phone trace of 2026-12-20 (Galaxy S24 Ultra, #1643's
head with the switch at `new`) shows no mask-sized upload in either direction.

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

### 9. Windows, directions and interruptions

- **A conversation in a pane** (list-detail on a tablet or in landscape). The flight lives in the app-level host and
  works in the window's coordinates, so a bubble in the detail pane flies to the full window. The message area of
  decision 6 is that pane's: the photo's part over the list pane, like its part over the bars, is drawn at the scrim's
  alpha and comes back out the same way.
- **RTL.** The rectangles are read from layout in window pixels, and a bubble publishes its four corners after its
  layout direction is resolved, so a mirrored conversation needs nothing of the flight. Predictive back's shift
  follows the edge the swipe came from, not the layout direction. The pager mirrors as today.
- **Rotation, a fold, a multi-window resize mid-flight.** The activity handles these itself and is not recreated. The
  flight is a progress between two rectangles that are read each frame (the bubble's live bounds, the viewer's
  rectangle in the current window), so it continues from the same progress and velocity towards the new rectangles;
  it does not restart or jump to its end. A predictive back in progress is cancelled by the system and returns as in
  decision 7.
- **Process death, or a change that recreates the activity** (font scale, locale, density). A flight is never saved.
  What is saved is the back stack, and that changes at frame 0 of each direction: the viewer's route is pushed at the
  tap and popped when closing starts. So the app comes back with the viewer open and at rest (during or after an
  opening) or closed with the bubble drawing its media (once a closing has begun), never part-way. The hole of
  decision 2 follows the back stack, not the flight, so it is restored with it.

### 10. Accessibility

- **Opening.** The stand-in and the scrim have no semantics. When the viewer's screen is applied, the conversation
  leaves the accessibility tree and focus goes to the opened page, whose media is described as today (the viewer's
  focus requester, kept); TalkBack reads it once. The bars follow in their usual order.
- **Closing.** At frame 0 the viewer leaves the accessibility tree and focus is asked back to the media of the
  message the viewer was showing, in its bubble: the flight's landing target, which is the bubble that opened it
  unless the person paged to another message. Without an origin for that message (scrolled away, not loaded), focus
  stays where the conversation had it before the viewer opened.
- Neither waits for the flight. PR 5 and PR 7 assert both on the semantics tree, and their hand lists check them with
  TalkBack.

### 11. Springs

Only the motion scheme's, read from it: the default spatial spring for the flight in both directions, effects for
the scrim and the controls. That is what 2.8 ships, and it is what Q-03 already says: `docs/DESIGN_SYSTEM.md` §5.1
keeps the viewer's transform on the default spring until `OpenMediaBenchmark` shows otherwise. PR 10 edits that
sentence with the code.

The flight gives the scheme's spring a visibility threshold of half a pixel of travel (the scheme's stiffness and
damping, unchanged). The half pixel is a named token in `core:ui`, added in PR 2 and used for the spring's rest and
for decision 5's smallest corner; it is not a literal in the flight. No literal duration or easing anywhere; the
predictive back figures are sizes, tokens in `core:ui` too.

Profile pictures are the exception (owner decision 2026-12-26, decision 12): they fly on `profilePictureSpec()`.

For a 1,500 px move the default spring (380, 0.8) reaches half a pixel in about 0.55 s and is within 1% after about
0.3 s. Nothing in this design waits for the rest.

### 12. Profile pictures

A profile picture flies from a profile's or info page to the viewer and back as a message's media does, with these
differences:

- **Its key has a place.** The header and the carousel can show the same photo at once, and only the tapped one may
  leave. The key is the user or chat, the photo's id, never its index, and the place (`MediaFlightPlace`). The viewer
  has one page for all of a photo's places.
- **It goes home by which photo it is** (`ProfilePhotoHomes`), not by where the viewer was opened. The header takes back
  the photo it shows, if that was tapped there or if the carousel does not have it: one the user set for a contact, or a
  public one. Every other photo goes to its place in the carousel, which the carousel scrolls to at once while the
  viewer covers the page (`CarouselFollowsViewer`). The page itself never scrolls.
- **The header's place can be as wide as the page,** where the user pulled the page down (`HeaderPicturePull`). The photo
  leaves from there and lands there, square at the top and with `extraLarge` corners at the bottom, and the header's
  scrim comes and goes with it.
- **Its place is what shows of it.** A photo that the window, a list or the carousel's mask cuts off leaves from its
  visible part and lands on it, square where it is cut; one of which nothing shows has no place, and the viewer fades
  out. The place's corners are read in every frame, as a press may be changing them (`mediaOrigin`).
- **It doesn't wait for the network.** A photo far down the carousel is several pages of TDLib's list away. The still
  flies at once, and stays in the viewer until that photo's page is there, or says why it cannot be.
- **It turns round without a jump.** Opened again on its way back, it goes on from where the finger let it go, the hold
  easing out on the same spring; a message's media lets go of it at once.
- **Focus goes back to it also where nothing flies,** as with reduced motion: to the picture that was tapped, if it
  still shows.
- **Its corners are relative.** An end's corners are a share of the largest radius its size has room for: 1 is a
  circle, 0 a square. They follow the flight's progress, past its ends too, and each frame takes its radius from the
  size it shows at. Radii in pixels, which bubbles keep, would flatten a growing circle in the first quarter of the way.
  The place says which of the two its corners are (`mediaOrigin`), and the finger's hold rounds the picture as a share.
- **Its spring bounces more.** `profilePictureSpec()` is the default spatial spring with a damping of 0.7. The scrim
  and what fades with it stay on the effects springs.
- **The finger pulls it in every direction** (`ProfilePhotoPull`, in the place of decision 7's vertical swipe). The
  point under the finger stays under it while the picture shrinks to 66% and gets rounder, up to 0.62 of a circle when
  it goes home to the header and 0.42 to the carousel, or not at all when that place is not on the screen. Both are
  whole at 29% of the page's height, aside counting half; the scrim follows the way up or down alone, gone at 42%. It
  closes past 13% up or down, or with a fling of 1.1 page heights per second the way of the pull, never for a pull or
  throw aside; else it springs back. The pull sits on the page (`PulledViewer`), after the zoom and before the pager,
  so the finger's first movement decides, however quick it is. A second finger ends it and never closes: the hold has
  the zoom in it while the picture springs back.
- **It takes a throw in every direction.** The finger's velocity splits: its part along the way home starts the
  progress, as a message's does (decision 11), and the rest starts a second spring, an offset from 0 back to 0 on the
  same spec, so the picture swings out in a bow.
- **It never lands much smaller than its home.** The spring passes its end by a share of the way, and on a large window
  the picture shrinks by many times a small home's size on that way. A throw is therefore limited by the ratio of the
  two sizes, and the size stops at two thirds of the home's, while the place goes on with the spring.
- **Its place stays empty until the flight rests.** A bubble draws its media again as soon as the flight reaches it; a
  round picture that floats free would show double while it bounces. What flies changes hands at the same moment as a
  message's (decision 4): from the first arrival the place's own picture flies, through the whole bounce, and the page
  draws nothing more, so the last frame of the flight and the place are the same pixels.
- **It passes under no message area** (decision 6). Its page can be open beside a conversation, whose message area would
  hide the picture as it leaves and lands.

## Alternatives considered

- **Finish ADR 0052's four PRs.** They shorten each wait but keep the two-sided transform, so points 1 and 3–5 of
  the context remain: the controls would still join after a first composition, the time would still be covered, the
  finger still could not hold the photo.
- **Shared elements with 1.12's configuration, a seekable transition for back.** Removes the hold at the start at
  best. Still moves the bubble's side, still measures by layout, still needs the corner layers and the blended clip.
- **Keep the viewer's screen composed between openings.** Nothing to compose at the tap at all. It costs a standing
  tree in memory and a second way for the screen to get its state, apart from its destination. It was held back as
  the fallback for "controls drawn" over 50 ms at 120 Hz in PR 6's phone measurement, and is not needed: on the
  Galaxy S24 Ultra (2026-12-22, ten openings of a photo) the controls were presented 44.4 ms after the tap in the
  median, 77.5 ms at worst, in the process's first opening.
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
| Transform at rest (`overlayEnter`, `overlayExit`) | ≤ 600 ms each | the same |
| Bounds-sized texture uploads and offscreen layers per transform | 0 | 0 |
| Pipeline compiles after the first opening and closing since install | 0 | 0 |
| Frames composed by the recomposer during a transform | none; the sliced composition is the only composition, and never pushes a frame over its limit | the same |
| The photo over a conversation bar at full opacity; a block of colour at the landing; a page shift | never (frame-stepped test, and the owner's eye) | the same |

Amended 2026-12-22 (owner decision): the composition row read "the sliced composition and the pager's prefetch are
the only composition, and never push a frame over its limit". The neighbouring pages are composed after the
transform, once the media rests open (decision 3).

Against v2.8.0's release run on the S24 Ultra (`OpenMediaBenchmark`, baseline profile): `closeMediaSumMs` 828 →
≤ 600, `overlayExitSumMs` 796 → ≤ 600, frame P90 7.8 → ≤ 6.5 ms, frame P99 19.3 → ≤ 12 ms. `openMediaSumMs` (29.8 ms)
changes meaning: it will end at the first frame in which the photo moves, target ≤ 25 ms, and a new `viewerReady`
section ends when the controls and the page have drawn, target ≤ 50 ms. The two are reported side by side with the
old definition in the PR that changes them, so the comparison with 29.8 ms stays honest.

The 60 Hz column is a proposal until it has been measured: the owner names the phone (`docs/RELEASE.md`'s Android
8–10 device), and the local coordinator runs the same commands on it.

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

Behind a temporary build-time switch, the Gradle property `pingogram.mediaFlight`, read into a constant in
`core:ui`. No setting in the app. The flight is the default; `-Ppingogram.mediaFlight=old` still builds what 2.8
ships, so one commit gives both for a comparison on the owner's phone, until PR 10 deletes the switch and the old
path. With the flight the default, CI runs the flight's tests; `MediaViewerTransitionTest`'s three cases of the old
transform run only in an `old` build.

## The PRs

Each under about 400 changed lines, with unit tests for new logic, previews for new states, goldens re-recorded only
where intended, and one changelog line for the PRs a person can notice (5 to 9).

PRs 1 to 8 change nothing a person sees while the switch defaults to `old`. The local coordinator merges each after
review, green CI and, where the PR asks for one, the phone measurement. PR 9, which flips the default, waits for the
owner's hand check. The session that writes them merges none.

| PR | Change | Rough size |
|---|---|---|
| 1 | Measurement: query 8 fixed, the rt-wait query, `docs/PERFORMANCE.md` §9 | 150 |
| 2 | `core:ui`: `MediaFlight`'s state and arithmetic (rectangles, crop, corner quadrants, the spring with its threshold token, the landing, new rectangles mid-flight), unit-tested, drawn nowhere | 350 |
| 3 | `core:ui`: the follower's drawing and the stand-in, the build switch, a frame-stepped test of the drawing | 350 |
| 4 | `core:ui`, then `feature:chat`: `mediaOrigin` (bounds, corners, the picture or minithumbnail the bubble draws, the hole), published beside today's modifier under the switch | 300 each |
| 5 | Opening: the host starts the flight at the tap; the scrim; the page follows and takes over; focus on the page; `MediaViewerTransitionTest` steps it. First phone measurement, with decision 5's mask question | 400 |
| 7 | Closing, in four: touches and focus at once with the live target and the system bars asked back at the start; the two-part draw at the bars and the list pane; the landing, with the screen below kept placed at alpha 0; what the bubble draws over its media riding on the flight | 400 each |
| 8 | Predictive back and the swipe down write the flight's offset; cancel and commit. Then the close from a zoomed photo | 300 |
| 6 | The viewer's screen composed in slices; controls, position and neighbours with the first state; the settle gates removed on the new path. Its phone measurement decided the fallback: not needed (controls presented 44.4 ms after the tap in the median at 120 Hz) | 350 |
| 9 | Video and GIF: the surface uncovered at the first frame and following the flight on the way back (the playing frame as the still is deferred, decision 2); the low-RAM decode rule; the bubble's dark-theme dim carried into the flight's first frames. The default flips to `new` in a PR of its own, last | 350 |
| 10 | The old path deleted (`sharedMediaBounds`, `sharedMediaViewerBounds`, the blended viewport clip, the corner layers, the enter gate and exit hold) with its tests; `docs/DESIGN_SYSTEM.md` §5 and §5.1, `docs/ARCHITECTURE.md` and `docs/PERFORMANCE.md` §9 updated | deletions mostly |

PRs 3 to 9 are stacked where one needs another, with "Depends on #N" at the top, in the order of the table: PR 6
comes after PR 8, once PR 5's phone measurement is in.

## Consequences

- `SharedTransitionLayout` stays around the app for the avatar, search and New chat transforms; the viewer no longer
  uses it.
- `OverlayHost` gains two always-composed draw nodes and the slicing of an overlay's first composition. Other overlay
  destinations, if any are added, get the slicing for free.
- The viewer's pager, zoom, toolbar, dialogs, sharing and view model are not rewritten; they lose their "settled"
  gates.
- A bubble publishes more than its corners. Media that the viewer does not show publishes nothing, as today.
- ADR 0052's "done when" is carried into the table above; its PRs 1b to 4 are not built.

## Questions put to the owner, answered 2026-12-19

1. **The spring.** The default spatial spring both ways, as 2.8 ships and as Q-03's own text already has it
   (decision 11).
2. **A low-end phone.** The owner names one; the local coordinator runs the 60 Hz column on it. Until then that
   column is a proposal.
3. **The rollout.** The build-time switch, as described.
4. **Other apps.** The owner records the gallery and one messenger in slow motion as a private reference. Nothing is
   committed or linked, and PR 1 does not wait for it.
5. **Entry points.** Search and notifications keep opening the chat. Opening the viewer from them is out of scope.
