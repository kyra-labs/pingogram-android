# 0054. A photo editor before sending: crop, rotate and draw

- Status: accepted (owner, 2026-12-20); §3's hand-over amended (owner, 2026-12-21)
- Issue: #1263, scheduled by the owner on 2026-12-20 for crop, rotate and draw; video trimming is a later
  step
- Concerns `core:domain` (the edit), `core:data` (`attachment/`: applying it), `core:navigation` (the route), `core:ui`
  (the result's hand-over, the drawing colours), `feature:media` (`photoeditor/`, beside `stickermaker/`, and the story
  composer's `storypost/`), `feature:chat` (`ui/attach/`), `:app` (the route's wiring), `benchmark/`, `tools/benchmark/`,
  and, once built, `docs/ARCHITECTURE.md` (Files and media), `docs/DESIGN_SYSTEM.md` §6 and §13 and
  `docs/PERFORMANCE.md` §1 and §9
- Stays out of the media viewer rewrite (ADR 0053): `MediaViewerScreen.kt`, `MediaPage.kt`, `DismissState.kt`,
  `core:ui`'s `transition/` and `OverlayNavigator`/`OverlayHost`

## Context

Users ask to crop, turn and mark up a photo before it goes (#1263). Today a picked photo goes as it is: the attach
preview (`feature:chat`, `ui/attach/AttachPreviewSheet.kt`) and the story composer (`feature:media`, `storypost/`) can
remove, reorder and caption, nothing else.

What the code already gives:

- **Both entry points hold the same thing.** Each picked photo is copied and prepared by `AttachmentRepository`
  (`core:data` `attachment/AttachmentPreparer.kt`) into its own `uploads/<id>/` directory (`UploadFiles`) as an
  `Attachment.Photo`: "a JPEG of width × height pixels, upright (its EXIF orientation applied), without metadata",
  its longer side at most `MAX_PHOTO_SIDE` (2560), quality 87.
- **"Send without compression" re-reads the gallery.** The preview keeps the compressed copy and each item's gallery
  URI; with the switch on, `ChatAttachments.withOriginals` prepares each photo again at send time as
  `AttachmentKind.Original`: a JPEG copied with its image data as it is and its metadata removed (`JpegMetadata`), or
  any other image written anew as a JPEG of at most `ORIGINAL_MAX_SIDE` (8192), sent as a document.
- **The sticker maker** (`feature:media` `stickermaker/`) already pinches, pans and
  draws a photo in the draw phase (`StickerCanvas.kt`: `cropGestures`, `drawPhoto`, the crop read only in the draw
  phase and committed when the fingers lift), offers "Zoom in" and "Zoom out" as custom actions, and keeps its state
  across process death in plain bundle types (`MakeStickerSaving.kt`). It crops to a square only, and exports by
  capturing its on-screen layer, which suits a 512 px sticker and not a photo.
- **No navigation result exists yet.** Routes are type-safe (`@Serializable`, `core:navigation` `MainRoutes.kt`);
  results so far go through `@Singleton` flows inside one feature (`ShareResults`, `ForwardResults`).
- `minSdk` is 26: bitmap pixels live in native memory, and `BitmapRegionDecoder` decodes parts of a JPEG.

## Decision

### 1. The edit is data, applied to whichever picture is sent

An edit is a small immutable value in `core:domain`, `PhotoEdit`, never a picture:

- `crop`: a rectangle in the upright source's coordinates, as fractions of its width and height (0 to 1), so the same
  edit fits the 2560 px compressed copy and the original alike;
- `quarterTurns` (0 to 3, counter-clockwise) and `flipped` (horizontal, applied before turning);
- `strokes`: each a tool (`Pen` or `Marker`), a colour (ARGB, fixed when drawn), a width (a fraction of the cropped
  picture's shorter side) and its points (`FloatArray`, x and y in the source's coordinates as fractions), so a stroke
  stays on what it was drawn over when the crop changes afterwards.

`PhotoEdit` also gives, in pure Kotlin, the output size for a source size and a longest side, the 3 × 3 matrix from
source to output (the screen and `core:data` use the same one), and whether it changes anything (`isIdentity`). The
editor's history (`PhotoEditHistory`: undo, redo, reset, at most 100 steps) is a list of these values; erasing,
resetting and turning are steps like drawing. Points are thinned when a stroke ends (Ramer–Douglas–Peucker at a
quarter of a density-independent pixel of the screen's picture), so a page of scribbles stays a few tens of
kilobytes.

The preview keeps the unedited photo and the item's `PhotoEdit`; the photo shown and sent is the edited one. So
editing again starts from the unedited photo with the previous edit (nothing is lost to an earlier crop), and
switching "Send without compression" on after editing applies the same edit to the original at send time.

### 2. Applying it: `core:data`, off the main thread, never the whole picture

`AttachmentRepository` gains `edit(photo: Attachment.Photo, edit: PhotoEdit): Outcome<Attachment.Photo>` (its longer
side at most `MAX_PHOTO_SIDE`, the constant an unedited photo uses, so callers pass no size) and
`prepare(uri, kind, edit)`, both on the injected IO dispatcher, implemented by a new `attachment/PhotoEditWriter`:

1. `BitmapRegionDecoder` opens the source JPEG (always one the preparer wrote: the compressed copy, upright; or the
   original prepared again at send time, whose pixels are as the camera stored them, with its EXIF orientation kept
   as the file's only metadata, which §2 reads and applies before the edit, whose crop is in upright coordinates).
   Only the crop's region is decoded, with the power-of-two `inSampleSize` that keeps it at least the output's size,
   and in **bands** of at most 1 megapixel each. A 50 MP original is never decoded whole.
2. Each band is drawn into the output bitmap (`ARGB_8888`, the output size) through the edit's matrix, flip and turn
   included, then the strokes are drawn over the whole output once (`android.graphics.Path`, round caps and joins;
   the marker at 50% alpha as one path per stroke, so a stroke never darkens where it crosses itself).
3. The output is written as the preparer writes photos (`AndroidMediaProcessor`) into a new
   `UploadFiles.newUploadDirectory()`: a fresh encode,
   so the file carries no EXIF, XMP, ICC or location at all; compressed at `JPEG_QUALITY` (87), an original at
   `ORIGINAL_JPEG_QUALITY` (100), as `Attachment.Photo` or, for an original, `Attachment.Document` as today.

Peak memory is the output bitmap plus one band: about 20 MB for a compressed photo (2560 × 1920), and about 52 MB
for an edited original at the cap below (4096 × 3072), whatever the source's size, a 50 MP photo included.

Limits:

- **Compressed** output never passes `MAX_PHOTO_SIDE`, so it is always within what Telegram takes as a photo (at most
  10 MB, width + height at most 10,000, a side at most 20 times the other). The crop cannot be made thinner than 1 : 20
  (`MAX_PHOTO_ASPECT`), so an edit never turns a photo into a document.
- **An edited original** is written at most `EDITED_ORIGINAL_MAX_SIDE` on its longer side (4096, owner decision
  2026-12-20), because the JPEG encoder needs the whole output bitmap: 8192 × 6144 would hold 201 MB, more than the
  low-end phone of `docs/PERFORMANCE.md` (a Redmi Note 5A, 2.7 GB) gives an app. An unedited original still goes as
  today.
- If the output bitmap cannot be allocated or the file not written, the call fails with a new
  `DomainError.PhotoEditFailed`: the preview keeps the unedited photo and says "Couldn't apply the edits" in a
  snackbar; the edit is kept, so "Edit" opens it again. A source that cannot be read fails with the existing
  `DomainError.PhotoInvalid`.

  Amended 2026-12-25: a snackbar is behind the attach preview's sheet, and the photo could be sent without its edit.
  The attach preview says it in the sheet, above the caption, and marks the photo; "Send" stays off until the edit is
  applied, undone (the editor's "Reset"), or the photo removed. A tap on the photo opens the edit again, as "Edit" does.
  The story composer does the same while picking, its line above "Next", which stays off: the story is neither composed
  nor posted while an edit is not applied. After a process death both wait too, also for an edit that was still
  being applied and for one too long to keep that no file could be written for (§3), which starts anew.

### 3. Where the editor lives, and how its result comes back

- **`feature:media`, package `photoeditor/`**, beside `stickermaker/`. It shares the sticker maker's pinch and pan
  (`cropGestures`), its draw-phase photo drawing and its zoom custom actions by moving those into an internal
  `feature:media` `editing/` file both use, with no change to the sticker maker (its goldens stay as they are). Its
  saved state follows `MakeStickerSaving.kt`: plain bundle types (the crop and matrix as `FloatArray`, strokes as
  one `FloatArray` of points plus parallel arrays of tool, colour and width).
- **The route**: `core:navigation` `PhotoEditorRoute(path: String, requestKey: String)`, full screen (`:app`'s
  `FULL_SCREEN` list, no navigation bar), wired in `:app` like `MakeStickerRoute`. The previous edit comes in through
  the editor destination's own saved state, under `photoEdit.start` (it does not fit a route argument), which its
  view model is given as an assisted argument; a feature opens the editor through `core:ui`'s
  `LocalPhotoEditorLauncher`, which `:app` provides.

  Amended 2026-12-21 (owner decision): as accepted, the previous edit came in "through the result key's saved state
  below". Navigation keys a view model's `SavedStateHandle` apart from its back-stack entry's, so the start goes in
  the editor entry's saved state, which the editor's screen hands its view model, and a feature opens the editor
  through the launcher.
- **The result** goes back through the **caller's back-stack entry's `SavedStateHandle`**, Navigation's own way of
  returning a result: the editor writes the encoded `PhotoEdit` under `photoEdit.<requestKey>` on
  `previousBackStackEntry` and pops. That handle is the entry's own (`NavBackStackEntry.savedStateHandle`), which
  Navigation keeps apart from those of the entry's view models, and the Chats tab's detail pane draws a conversation
  whose view model is in no entry at all. So the caller's screen reads it from the entry it is drawn in and hands it to
  its view model (`ChatViewModel` for the conversation and its attach sheet, `NewStoryViewModel` for the story
  composer), which applies it through `AttachmentRepository.edit`; the screen clears the key. The key and the encoding
  (`PhotoEditBundle`, plain bundle types, the same the editor saves its own state with) live in `core:ui`, which both
  features use and which already depends on `core:domain`; `core:navigation` keeps depending on nothing but
  serialization.

  Amended 2026-12-21 (owner decision): as accepted, the caller's view model read the result "from its own handle as a
  `StateFlow`" and cleared the key. Navigation keys a view model's `SavedStateHandle` apart from its entry's, which
  the editor writes to, so the view model never saw the result; the screen reads it and hands it over, as above.

  Why this and not the alternatives: a feature never calls another, and a `@Singleton` holder (the `ShareResults`
  way) would lose the edit if the process died between the editor closing and the caller collecting it, and would be
  shared state for every screen. The saved-state handoff survives process death on both sides and needs no new
  holder. An edit whose encoding passes the editor's saved-state budget (§8) is written beside the photo, in its
  upload directory, and the handle keeps only that file's path, so a saved state never nears Android's transaction
  limit.

### 4. Entry points

- **The attach preview** (`feature:chat`): an "Edit" icon button (`ic_edit`, "Edit photo") on each photo in the
  preview row, beside "Remove" in `MediaPreviewItem.kt`, for `Attachment.Photo` items only (not videos, GIFs,
  documents, or a photo Android could not decode, which already goes as a file). An edited photo shows a small
  "Edited" mark (decorative; screen readers hear "Edited" in the item's description).
- **The story composer** (`feature:media` `storypost/`): "Edit" on the selected photo and as a custom action in the
  pick strip (`PickStrip.kt`), beside "Move earlier", "Move later" and "Remove from story".

The attach preview comes first (PR 5): it is where #1263 asks for it. The story composer follows (PR 6).

### 5. Tools

- **Crop**: a frame over the photo with corner and edge handles (48 dp touch targets), the photo pinched and panned
  under it, and the ratios as one single-choice group: Free, Original, Square, 3 : 2, 4 : 3, 16 : 9, with a
  "Portrait" toggle that swaps them (2 : 3, 3 : 4, 9 : 16). A new ratio fits the largest such frame around the
  current one's centre. The toggle follows the frame: a turn, an undo or a redo that leaves it taller than wide sets
  it.
- **Rotate** by 90° counter-clockwise, one button; **flip** horizontally, one button: it costs one sign in the matrix.
- **Draw**: pen (opaque, round), marker (50% alpha, three times the pen's width), eraser (removes each stroke it
  touches; owner decision 2026-12-20), a colour, and a stroke size.
- **Colours**: the theme's `primary`, `secondary` and `tertiary`, resolved to ARGB when drawn (a drawing does not
  change with the theme later), then six fixed ones the same in every theme: white, black, red, yellow, green, blue.
  The fixed ones are `core:ui`'s `DrawingInk`, as `StickerInk` is for stickers (content that goes to others, not
  theme tokens); PR 4 notes the exception in `docs/DESIGN_SYSTEM.md` §2.
- **Size**: a slider of five steps, from about 2 to 24 dp on the screen's picture, stored as a fraction (§1).
- **Undo, redo** in the top bar; **Reset** (in each mode's options) goes back to the unedited photo, itself undoable.
- **Text and stickers** are left out of this version, as the owner's reply on #1263 says.

### 6. Performance

On every phone, high-end and low-end, the same design:

- **Edit on a screen-sized picture.** The editor shows the photo through Coil at the window's size (`TdlibFileImage`
  is not involved: the file is local), hardware bitmaps allowed (the editor never reads its own pixels back): about
  3.7 MB on the 720 × 1280 Redmi Note 5A, 15 MB on a 1440 × 3120 phone. The full picture is only ever read by §2.
- **Gestures in the draw phase.** Crop, pinch, pan and the frame's handles change local state read in the draw phase
  and send one event when the fingers lift (as `StickerCanvas` does): dragging recomposes nothing.
- **Strokes without recomposition.** Drawing is a `Modifier.Node` (`PointerInputModifierNode` and
  `DrawModifierNode`) that appends each pointer change's historical points and its position to a path it holds
  (not snapshot state) and calls `invalidateDraw()`; the finished stroke goes to the view model once, on lift. The
  finished strokes are drawn from a `GraphicsLayer` recorded again only when the list changes, so a frame draws one
  layer and one path, however many strokes there are.
- **Rotation and the ratio change** animate in a `graphicsLayer` (draw phase) on the motion scheme's springs.
- **Export** is §2's, on the IO dispatcher, its peak bounded by the output, not the source.

Benchmarks (PR 7), in `benchmark/` as `PhotoEditorBenchmark`, both compilation modes:

| Metric | Budget with the Baseline Profile | Without a profile | How measured |
|---|---|---|---|
| Open the editor (tap "Edit" → the photo drawn) | ≤ 200 ms median | ≤ 300 ms | `TraceSectionMetric("openPhotoEditor")`, an async section from the tap (`feature:chat`) to the frame after the photo (`photoeditor/`) |
| Drawing (20 strokes) | 0 frames > 32 ms, stutter ≤ 0.5% | ≤ 5 frames > 32 ms, stutter ≤ 0.5% | `FrameTimingMetric` while UiAutomator draws, as the scroll benchmarks are budgeted (ADR 0042, 0051) |
| Export of a 50 MP photo without compression | peak PSS ≤ 100 MB above rest | same | `PhotoExportMemoryTest` (`core:data`, on the phone): PSS sampled while `PhotoEditWriter` writes |

Amended 2026-12-22 (PR 7): as accepted, `MeminfoMetric` was to be sampled during the export in the app. That export
runs only as the photo is sent, and the benchmark, on the owner's own account, sends nothing, so the writer is called
in a test app of its own. Its rest is that app's, not the editor's; the rise above it is the export's either way.

The 50 MP photo (8160 × 6120) is our own pixels, generated on the host by a script in `tools/benchmark/` and pushed
with adb before the run; it is never committed. `benchmark/budgets.json` is protected, so the owner set the budgets
after a run on the phone.

**Measured** on the owner's S24 Ultra on 2026-12-22, and accepted as they are here: the editor opens in a median of
82.3 ms with the profile and 89.7 ms without; the strokes have no frame over 32 ms either way, stutter 0.12% and 0.02%;
the export rises 49.2 MB above rest (median of five, at most 90.1 MB). `docs/PERFORMANCE.md` §9 has the ranges.

### 7. Design (`docs/DESIGN_SYSTEM.md`, M3 Expressive)

Our own look, following the app's theme (light, dark, AMOLED, high contrast; owner decision 2026-12-20) like the
sticker maker:

- **Top**: a small `TopAppBar`: Close (`ic_close`), "Edit photo" in `titleLargeEmphasized` (a heading), Undo and
  Redo `IconButton`s with tooltips (disabled when there is nothing to undo or redo), and "Done", a default `Button`
  (`ButtonDefaults.shapes()`, `labelLargeEmphasized`, a `LoadingIndicator` in its label's place while §2 runs).
- **The photo** on `surfaceContainerLowest`, at most `contentMaxWidth`, `large` corners while not cropping; the crop
  frame in `onSurface` over a `scrim` at 50% outside it, its handles drawn in the draw phase.
- **The tools**: a `HorizontalFloatingToolbar` (standard colours) at the bottom holding the two modes, "Crop" and
  "Draw", as connected `ToggleButton`s; above it, the chosen mode's options: for crop, the ratios as a horizontally
  scrolling connected `ButtonGroup` (single choice), then Rotate and Flip `IconButton`s and Reset (`TextButton`); for
  draw, Pen, Marker and Eraser as connected `ToggleButton`s, the colours as a row of 48 dp swatches (the chosen one
  morphing from a circle to `MaterialShapes.Cookie9Sided` with a ring in `primary`), and the size as the expressive
  `Slider` with five stops and a dot showing the size beside it. Modes change with a crossfade on the effects springs.
- **Landscape and expanded windows**: a `VerticalFloatingToolbar` at the end, the options in a column beside it, the
  photo taking the rest. Right to left mirrors the controls, never the photo or a drawing.
- **200% font**: the controls are icons with tooltips and keep their size; the ratio labels scroll; "Done" may take
  two lines.
- **Motion**: rotating turns the photo on the default spatial spring, a new ratio moves the frame on the fast spatial
  spring, both in the draw phase; with animations off they jump.
- **Leaving with changes** asks first in a `BasicAlertDialog`: "Discard your edits?" with "Keep editing" and
  "Discard" (in `error`); without changes, Close and back leave at once. Predictive back previews leaving only when
  nothing would be lost.

**TalkBack**: every control has a label and its state ("Crop, selected", "Ratio 4 : 3, selected"). The crop can be
done without dragging: the frame is one node ("Crop, 4 : 3, 80% of the photo") with custom actions "Move left",
"Move right", "Move up", "Move down" (5% of the photo each), "Larger", "Smaller", and the photo's "Zoom in" and
"Zoom out"; rotating, flipping and resetting are announced politely ("Turned 90°"). Drawing is the one thing a
screen reader user cannot do usefully: explore by touch takes single-finger touches, and a double tap and hold draws
without any feedback. They can choose tools, colours and sizes, hear how many strokes there are ("Drawing, 3
strokes"), and undo, redo, "Clear drawing" (a custom action) and reset; the ADR does not promise more.

### 8. Edge cases

- **Process death mid-edit**: the editor's state (the edit, the history's position, the mode) is saved as in §3 and
  comes back; the source photo is in the caller's upload directory and survives with it. If the source is gone (the
  cache was cleared), the editor says "This photo isn't available anymore" with Close. The whole history stays in
  memory, but the saved state keeps within a fixed budget of 40 KB (Android advises under 50 KB; near 1 MB it throws
  `TransactionTooLargeException`, owner decision 2026-12-21): the edit shown first, then undo steps from newest to
  oldest, then redo steps, so a restored editor loses only its oldest steps. When the edit shown does not fit on its
  own, its lines go to a file in `noBackupFilesDir` (`PhotoDrawingRepository`) and the saved state keeps only that
  step, without them, and the file's name; the file goes when the editor closes.
- **Leaving with unsaved edits**: asks first (§7).
- **Offline**: nothing in the editor or §2 touches the network.
- **HEIC and other formats**: the editor never opens the gallery file; it opens the preparer's JPEG, which Android
  wrote from whatever it could decode. With "Send without compression", the original is prepared again by the
  preparer, as today, before the edit is applied.
- **Very wide or tall photos**: past 1 : 20 they already go as files and get no "Edit"; within it, the crop keeps
  them within it (§2).
- **A photo that fails to decode** in the editor: "Couldn't open this photo" with Close; the item stays as it was.
- **A failed export**: §2's line in the attach preview, which holds "Send", and in the story composer, which holds
  "Next"; both also after a process death.

### 9. No new dependency

Everything above is the platform (`BitmapRegionDecoder`, `Canvas`, `Path`, `Bitmap.compress`), Compose Material 3
1.5.0 (`HorizontalFloatingToolbar`, `VerticalFloatingToolbar`, `ButtonGroup`, `ToggleButton`, `Slider`) and Coil, all
already in `gradle/libs.versions.toml`.

## Alternatives considered

- **Bake the edit into a file at once, and send that.** Simpler, but an edit made before "Send without compression"
  would then apply to the 2560 px copy, or be lost when the original is prepared again; and editing again would crop
  an already cropped picture.
- **Capture the screen's picture, as the sticker maker does.** Sends a screen-sized photo; fine for a 512 px sticker,
  not for a photo.
- **Decode the whole picture to export.** 200 MB for a 50 MP photo: an out-of-memory error on low-end phones.
- **A `@Singleton` result holder, or a `core:domain` repository of edits.** Lost on process death between the screens,
  and shared state for one hand-over (§3).
- **The editor in `feature:chat`.** The story composer, in `feature:media`, could not use it.

## The PRs

Each under about 400 changed lines, each from fresh `origin/main` with its tests, its goldens (light, dark, 200%,
landscape, right to left) and previews for each new screen state:

1. `core:domain`: `PhotoEdit`, its geometry and `PhotoEditHistory`, with unit tests (no Android).
2. `core:data`: `PhotoEditWriter` and `AttachmentRepository.edit`/`prepare(…, edit)`, with Robolectric tests on
   generated JPEGs (bands, turns, flip, strokes, no metadata in the output, the size caps, `PhotoEditFailed`).
3. `feature:media` `photoeditor/`: the route, the screen with crop, rotate and flip, the shared `editing/` gestures,
   saving across process death, the discard question; reachable from nothing yet.
4. Drawing: the stroke node, pen, marker, eraser, colours and size, undo and redo.
5. The attach preview's "Edit", the result hand-over, the "Edited" mark, and the edit applied to originals at send.
6. The story composer's "Edit".
7. `PhotoEditorBenchmark`, the fixture script and the proposed budgets (left open for the coordinator: it touches
   `benchmark/budgets.json`).

CHANGELOG, Unreleased, one line per PR a user sees:

- PR 5: "Edit a photo before sending it: crop, rotate, flip and draw on it from the attach preview."
- PR 6: "Edit a photo before posting it to your story."

## Consequences

- Pingogram gains its first navigation result (`core:ui`'s `PhotoEditBundle` and key); later results (a picked
  location, a picked contact) can take the same way.
- An edited original is at most 4096 px on its longer side; an unedited one is not.
- The sticker maker's gestures move to a shared file in `feature:media`, unchanged.
- `docs/ARCHITECTURE.md` (Files and media), `docs/DESIGN_SYSTEM.md` (§6 "Photo editor", §13) and
  `docs/PERFORMANCE.md` (§1's new rows, §9) are updated by the PRs that build them.

## Questions put to the owner, answered 2026-12-20

The owner accepted each recommendation:

1. **An edited original's size**: at most 4096 px on the longer side (about 52 MB at peak), the same on every phone.
2. **The eraser**: removes each whole stroke it touches; no offscreen layer.
3. **The fixed colours**: white, black, red, yellow, green and blue, after the theme's three.
4. **Several photos**: "Edit" on each photo, one at a time.
5. **The editor's colours**: the app's theme, as the sticker maker.
6. **Text and stickers**: left out until crop, rotate and draw have shipped.
