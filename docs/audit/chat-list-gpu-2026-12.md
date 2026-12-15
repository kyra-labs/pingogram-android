# Chat list rendering audit, December 2026

Date: 2026-12-12 · Code at `ae8cf8b27` (`main`; material3 `1.5.0-rc01`, Compose BOM `2026.09.00`) · Read-only:
no code, test or golden was changed. **Every cost in the findings is an estimate from reading the code**; only the
"Measured" section is measured.

Scope: what the Chats tab draws in each frame while its list scrolls, in `feature:chats`, `core:ui` and `app`: fills,
layers, clips, shadows and blends, not Kotlin logic. The findings are ranked by what they would save on the
RenderThread's CPU side (recording and flushing drawing commands), since the measurements show the GPU is not what
slows the list.

## Measured

On `main`, 2026-12-12, S24 Ultra, two runs, with the bottom fade gone (the local session's traces):

- The GPU takes about 1.75 ms per frame at the median and is busy about a quarter of the time while the list
  scrolls. It is not what slows the chat list.
- The RenderThread's waits for a display buffer (`dequeueBuffer`) are buffer stuffing: the app is ahead of the
  display on 94–97% of frames.
- The frames that miss are stutter frames, which are being analysed separately. Which of the findings below matter
  depends on that analysis.

Paths: `…/chats/` stands for `feature/chats/src/main/kotlin/dev/kyralabs/pingogram/feature/chats/ui/`,
`core/ui/…/` for `core/ui/src/main/kotlin/dev/kyralabs/pingogram/core/ui/`, and `app/…/` for
`app/src/main/kotlin/dev/kyralabs/pingogram/`.

## Findings, ranked by what they would save on the RenderThread

| # | What is drawn, where | Every frame of a scroll? | Estimated RenderThread CPU cost: recording and flushing commands (from reading the code, not measured) | Cheapest change that keeps the look |
|---|---|---|---|---|
| 1 | **Path clips on segmented rows.** The pinned group's rows (`…/chats/ChatListScreen.kt:464`) and an open community's rows (`CommunityEntryRow.kt:105`, `CommunityRows.kt:43`) take `ListItemDefaults.segmentedShapes` (`ChatListItem.kt:235`). The first and last row of each group get uneven corners: `large` at the group's outer edge, `extraSmall` (4 dp) inside it. M3's clickable `ListItem` clips to its shape twice: `graphicsLayer { shape; clip = true }`, then `.background(container, shape).clip(shape)` (read from `material3` `ListItemKt.InteractiveListItem`). Compose hands uneven corners to Android as a path outline (`GraphicsLayer.setPathOutline`; only a "simple" round rect becomes `setRoundRect`), and Android 13+ clips to it. | Yes, while such a row is on screen. The pinned group sits at the top, so this hits the first screen of every scroll. | **High** while such a row is on screen. The GPU cannot clip to a path analytically, so the renderer builds a coverage mask for the clip on the CPU and uploads it. The mask is redone in every frame the content moves, and every draw inside the row is checked against it. This is the cost `docs/PERFORMANCE.md` §5 rules out ("No path clips on scrolling content"). | Clip segmented rows to a uniform shape and **paint** the group's container behind them instead of clipping to it. Give the list item Material's plain shapes (`ListItemDefaults.shapes()`, uniform corners) and a transparent container at rest, as other rows already have (`ChatListItem.kt:217`). Paint the segment's shape in `surfaceContainer` behind the row, as `DraggedRowContainer.kt` already does. It follows the row's press, focus and selection on the same springs as the list item. A plain `RectangleShape` would not do: the list item morphs its shape only while all its shapes are rounded-corner shapes. A filled convex path is drawn without a mask. Pixels at rest should not change, so goldens should stay the same. Check on a phone: the press morph of the first and last pinned row. |
| 2 | **Avatar fade-in layers.** An avatar photo that loads from disk or the network fades in (`core/ui/…/component/Avatar.kt:217-222`, `alpha = alpha.value`, and a circle clip where the kind has no mask). Meanwhile the placeholder under it fades out (`Avatar.kt:189`, `alpha = 1f - photoAlpha.value`). Both layers keep the default `CompositingStrategy.Auto`, so with alpha between 0 and 1 each one is drawn into its own offscreen buffer first. `FolderSlide.kt:153` describes the same mechanism. | Only while a fade runs (the effects spring, a few hundred ms). A fling through chats missing from the memory cache keeps several fades running at once. Images from memory snap in with no fade, so there is no cost when the cache already holds them. | **Medium**, during flings into uncached avatars. Each offscreen layer is a render pass of its own: the RenderThread sets up a target, records the layer's commands separately and composites the result. That is 2 per fading avatar, possibly 3–8 avatars at once. At rest the placeholder's layer is at alpha 0, and the renderer skips it. | Set `compositingStrategy = CompositingStrategy.ModulateAlpha` on both layers, as `FolderSlide.kt:165` and `core/ui/…/transition/SharedFade.kt:58` do. The photo is one bitmap draw, so the result is the same pixels. In the placeholder, the initials overlap the fill, so mid-fade they blend a little differently, which is invisible in a short fade. To keep it exact, change only the photo layer. |
| 3 | **Every clickable row's two layers.** The same `ListItem` code as #1 wraps each row (`ChatListItem.kt:125`) in 2 render nodes, both clipping to the resting shape: `CornerExtraSmall`, a 4 dp round rect. At rest, `shadowElevation` is 0 and the container is transparent (`ChatListItem.kt:217`), so the GPU skips the fill. | Yes, every visible row (about 10–12). | **Low–medium**: the RenderThread replays about 2 extra nodes per row (save, transform, clip, restore), about 24 per frame. Round-rect clips need no mask, and a row's avatar and text sit inside the corners, so most draws are not clipped at all. | None needed. If #1 is done, giving plain rows a resting shape with zero corners (a rounded-corner shape, not `RectangleShape`, which would stop the morph) turns their clips into rect clips, with no visible change, since the container is transparent at rest. |
| 4 | **Two full-screen fills of one color.** The window paints the theme's `background` (`app/…/MainActivity.kt:444`), the one layer `docs/PERFORMANCE.md` "Overdraw" asks for. Then the sheet paints `surface` over nearly all of it (`core/ui/…/component/ContentSheet.kt:71`). Every scheme sets `background` and `surface` to the same color (`core/ui/…/theme/Color.kt:77/79`, `ColorScheme.kt:121-122` AMOLED, `DynamicColorScheme.kt:160/162` and `207/209`). The surround strip above the sheet and behind its two corners (`ContentSheet.kt:68`, `sheetSurround`) is needed. | Yes. | **Low** on the CPU: one extra fill command per frame. Its saving is GPU fill (≈4.4 Mpx on a 1440×3120 panel), which the measurements show is not the bottleneck. | Leave the sheet's fill out where it lies straight on the window and its color equals the window's. Then paint `color` only inside the two top corners: a round rect drawn under rect clips of the two corner squares, in `sheetSurround`. Keep the clip (`ContentSheet.kt:70`): rows still scroll under the rounded corners. Keep the fill where something else lies under the sheet: with two panes, `app/…/ui/ChatsListDetail.kt:223` paints `surfaceContainer`. Goldens should not change. |
| 5 | **Shadows of the two floating bars.** The folder tabs (`…/chats/FolderTabs.kt:114-121`, `CircleShape`) and the navigation bar (`app/…/ui/PingogramNavigationBar.kt:175-179`, `FloatingToolbarDefaults.ContainerShape`) each have a `Surface` with `shadowElevation = ContainerExpandedElevationWithFab`, an ambient and a spot shadow. Both float over the moving list (`FolderBar.kt:56` `zIndex(1f)`; `PingogramApp.kt:282`). | Yes. The bars stay still, but the frame under them changes. | **Low**: a few extra draws per bar. The outlines are round rects, so the shadows take the renderer's analytic round-rect path, with no blur pass and no mask to build. | No change proposed: the shadow is part of the look (`docs/DESIGN_SYSTEM.md` §13.3). |
| 6 | **The folder bar's edge fade.** `FolderBar.kt:126-148` (`fadeIntoBar`) paints two horizontal gradients of the bar's own color over the chips, inside the bar's clip. | Yes, while the folder bar shows. | **Low**: two gradient rects, each about 48 dp × the bar's height. | None. This already replaced `fadingEdges` (`core/ui/…/component/TabScroll.kt:102`, `Offscreen` + `DstOut`), which nothing on this screen uses now. |
| 7 | **Row decorations at rest.** Several are drawn only during an action: the swipe background stops drawing when settled (`ChatRow.kt:313`); the swipe icon's scale layer and `revealedBy` layer exist only while swiping (`ChatRow.kt:357`, `373`); the dragged container only while dragged (`DraggedRowContainer.kt:15`); the selection's `saveLayer` only during its fade (`core/ui/…/component/AvatarSelection.kt:142-151`). The rest always draw, cheaply: the online dot is two `drawCircle` (`OnlineIndicator.kt:90-91`); polygon avatars are masked once into the bitmap and drawn unclipped, circles clip analytically (`AvatarClip.kt`, `Avatar.kt:217-221`); the archive tile is a filled `medium` shape (`ArchiveRow.kt:189`); a story item clips to a `large` round rect and strokes its ring (`stories/StoryRings.kt:157`, `192`); badges are M3 `Badge` fills, with no layer. | Only the always-drawn ones. | **≈0** | None. |
| 8 | **Containers that draw nothing.** The navigation scaffold (`PingogramApp.kt:232`), the chats `Scaffold` (`ChatListScreen.kt:181`) and the top bar (`ChatListTopBar.kt:259`) are transparent. The navigation bar's layer (`PingogramNavigationBar.kt:128-131`) stays at alpha 1 while the list scrolls, because the bar hides only when a screen asks (`core/ui/…/component/NavigationBarVisibility.kt:25`), not on scroll. Its icon layers (`:345`) are at 0 or 1 except while switching tabs. Its tab clip is a circle (`:298`). | — | **0** | None. |
| 9 | **Transitions only.** The folder slide (`FolderSlide.kt:161-166`, `ModulateAlpha`) draws a second list only while sliding. Item animations (`ChatListScreen.kt:524`, `animateItem`) add a layer only while a row moves. The overscroll stretch layer is allocated at a list's end (`docs/PERFORMANCE.md` §5, owner decision 2026-12-08). | No. | — | None. |

Not found anywhere on this screen's path: `RenderEffect` or other blur (`BlurredMinithumbnail` blurs on the CPU,
once), `BlendMode` over the list, `CompositingStrategy.Offscreen`, or a gradient over the rows.

## Overdraw on the Chats tab (one pane, compact)

| Area | Opaque layers |
|---|---|
| Behind the top bar | window `background` + surround strip `surfaceContainer` (2×) |
| Plain rows | window + sheet `surface` (2×); rows add nothing at rest |
| Pinned and community groups | window + sheet + row container `surfaceContainer` (3×) |
| Under the folder tabs and the navigation bar | window + sheet (+ group) + shadows + bar fill (3–4×, small areas) |

With #4 done, the plain rows' area drops to 1×, and the groups and the area behind the top bar to 2×. That saves GPU
fill only, which the measurements show is not the bottleneck.

## What the local session should measure on the phone

Each fix goes in as a draft PR and is merged only after it is measured. For each finding: a release (`foss`)
build, a Perfetto trace with the `gfx`, `view` and `hwui` categories, and the same gesture before and after the
change. Compare the RenderThread's time per frame without its `dequeueBuffer` wait (recording and flushing the
commands), and whether the stutter frames change.

1. **Path clips on segmented rows.** Fling the Chats tab from the top with three or more pinned chats, and again
   with the list scrolled so that no pinned or community group is on screen. The difference in the RenderThread's
   time between the two parts is the path clips' cost. After the fix, the two parts should match. Also check by
   eye: the press morph on the first and last pinned row.
2. **Avatar fade-in layers.** Clear the app's image memory cache (force stop), then fling through a folder of
   chats with photos. Count the offscreen layers per frame in the trace and compare the RenderThread's time,
   before and after. Repeat the fling once the avatars are cached: there should be no difference there.
3. **Every row's two layers.** Measure only if #1 is done and extended to plain rows: compare the RenderThread's
   time in a steady fling through plain rows, before and after.
4. **Duplicate full-screen fill.** Use "Debug GPU overdraw": plain rows show blue (2×) before and no tint after.
   Its saving is on the GPU, which is not the bottleneck: lowest priority.
5. **Floating bars' shadows.** No change proposed. To confirm the estimate, compare the RenderThread's time in a
   fling with the folder bar shown and hidden (a single folder).
6. **Folder bar edge fade.** No change proposed. Nothing to measure unless #5 shows the bar is expensive.
7. **Row decorations at rest.** Nothing to measure: they draw only during their action, or cost a few simple draws.
8. **Containers that draw nothing.** Nothing to measure. "Debug GPU overdraw" over the top bar should show the
   window plus the surround strip (blue), no deeper.
9. **Transitions only.** Nothing to measure for a scroll. The `ChatListScrollBenchmark` frame timings should stay
   within budget after each fix.
