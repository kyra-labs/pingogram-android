# Material 3 Expressive full audit (2026-12-08)

Read-only audit of the code on `main` at `28a0f70ce`, plus checks on a phone (Galaxy S24 Ultra, Android 17,
dark theme, font scale 1.08, installed release build `0.0.0-dev`). No code was changed.

**Scope:** (1) spacing, sizes and shapes, (2) the Google Sans Flex implementation, (3) motion physics:
consistency, missing motion, predictive back, and the lag when a photo opens and closes, (4) nativeness,
(5) color, and (6) ideas worth adding.

**Sources**

- Project rules: `docs/DESIGN_SYSTEM.md`, `CLAUDE.md`, the ADRs, and the earlier audits in `docs/audit/`.
- Material 3 Expressive values: the published M3 token tables (type scale, corner radius scale, motion springs,
  color roles, component tokens). m3.material.io itself is rendered by JavaScript and could not be fetched
  directly; the same values were read from a local reference copy.
- Fetched from the web on 2026-12-08: the Compose Material 3 release notes, `ExpressiveMotionTokens.kt` in
  androidx, the `MotionScheme` API reference, the Google Fonts metadata and the GitHub README of Google Sans Flex.
- The bundled font file, parsed directly (`cmap` and `fvar` tables).

**How to read the findings**

- Severity: **High** = users see it or it breaks a rule; **Medium** = inconsistent or below guideline;
  **Low** = polish.
- Check: **code** = the cited lines were re-read after the sweep found them; **sweep** = found by a module-wide
  sweep and not re-read line by line; **device** = seen on the phone; **needs device** = cannot be proven from code.
- "Documented deviation" = the design doc decides it on purpose. These are not defects; they are listed so the
  owner can re-confirm them against Material.

---

## 1. Summary

The app is in good shape. Feature modules hold no literal colors and no literal `dp`; every animation that exists
takes its spec from `MaterialTheme.motionScheme`; all 30 type styles set every variable axis; the platform
integration (notifications, sharing, predictive back, adaptive panes) is ahead of most third-party clients. The
first motion audit's fixes held: no regression was found.

What remains, most important first:

| # | Finding | Area | Severity |
|---|---|---|---|
| 1 | Google Sans Flex has no Cyrillic or Greek glyphs, so those languages render entirely in the system fallback, with tracking that was tuned for Google Sans Flex (TY-01, TY-02) | Type | High |
| 2 | Voice messages and music stop when the app leaves the foreground: no media session, media notification or output switcher (NA-01) | Native | High |
| 3 | Feed media labels use `inverseOnSurface` on the dark media overlay in dark theme, about 1:1 contrast (CO-01) | Color | High |
| 4 | AMOLED removes the incoming bubble's container, fully so at medium and high contrast (CO-02) | Color | Medium |
| 5 | `primary` / `tertiary` / `error` preview text on a selected chat row falls to about 2.3:1 at medium contrast; the muted badge disappears there (CO-03, CO-04) | Color | Medium |
| 6 | Emphasized styles are used as the default: `labelLargeEmphasized` 185 times, `titleLargeEmphasized` 108 (TY-04) | Type | Medium |
| 7 | Optical size follows the `sp` value, not the rendered size, so at large font scales text uses the wrong optical cut (TY-05) | Type | Medium |
| 8 | Pager swipes, two reorder drags and five swipe-commit rules sit outside the motion system (MO-07, MO-08, MO-09) | Motion | Medium |
| 9 | Six visible state changes use a plain `BackHandler` with no predictive-back preview (MO-10) | Motion | Medium |
| 10 | The token lint covers `feature/*` only; `core/ui` components and `app` hold about 40 literal sizes (SP-01) | Guidelines | Medium |
| 11 | Dialogs built by hand differ in padding, title style and width limits; cards use three radii (SP-08, SP-09) | Guidelines | Medium |
| 12 | Missing platform pieces: notification bubbles, keyboard GIF/image commit, Custom Tabs, widget previews (NA-02, NA-03, NA-05, NA-07) | Native | Medium |
| 13 | `material3` is pinned to `1.5.0-rc01`; `1.5.0` stable was released on 2026-12-02 (G-01) | Build | Medium |
| 14 | Opening and closing a photo drops frames in the first quarter second of both directions and on the first frame of the close: up to 9 of 30 frames lost, single frames of 40 to 95 ms (MV-01 to MV-04) | Motion | High |
| 15 | The predictive-back preview of pages, tabs and the conversation is a see-through double exposure; a cancelled back on a conversation snaps (PB-01, PB-02) | Motion | High |
| 16 | 39 places change state with no motion at all (§4.2) | Motion | Medium |

Rows 14 to 16 were added after the first pass and are not ranked against rows 1 to 13.

---

## 2. Guidelines: spacing, sizes, shapes

### 2.1 What is right

- The shape scale is Material's: 4 / 8 / 12 / 16 / 20 / 28 / 32 / 48, with `CircleShape` as "full" (`Shape.kt:28-37`).
- Spacing is 4 / 8 / 12 / 16 / 24 / 32, and window margins are 16 (compact) and 24 (medium and wider), as Material's
  layout guidance has them.
- Feature modules contain **0** non-zero `dp` literals and no `RoundedCornerShape(` of their own. The detekt rule
  `PingogramHardcodedToken` has no baseline and no `@Suppress`.
- Buttons pass `ButtonDefaults.shapes()` almost everywhere (569 uses), and 188 of 193 icon buttons pass
  `IconButtonDefaults.shapes()`, so the pressed shape morph is nearly universal.
- Bottom sheets all go through material3's `ModalBottomSheet`, so they keep its 640 dp width limit, 28 dp top corners
  and drag handle.
- `MaterialShapes` polygons appear only on badges, avatars and icon holders, never on a text container.

### 2.2 Findings

| ID | Sev. | Check | Finding | Evidence | Recommendation |
|---|---|---|---|---|---|
| SP-01 | Medium | code | The hardcoded-token rule scans `feature/*` only. `core/ui` components and `app` hold literal sizes it never sees. | Rule regex `FEATURE_PRODUCTION_SOURCE` in `build-logic/detekt-rules/.../PingogramHardcodedToken.kt`; literals at `core/ui/.../component/ExtraPaneWidth.kt:79,203,205`, `ListDetailPanes.kt:92-93`, `EmptyState.kt:94`, `Avatar.kt:398-400`, `WindowMargin.kt:39`; `app/.../ui/PingogramNavigationBar.kt:417`, `NewChatButton.kt:235`, about 25 lines in `app/.../widget/*` | Extend the rule to `core/ui` (outside `theme/`) and `app/.../ui`. Add tokens for the pane widths (360, 412) and reuse `contentMaxWidth` in `EmptyState`. Widgets (Glance) can stay exempt, but should read shared constants. |
| SP-02 | Low | sweep | Arithmetic on tokens makes off-grid values the rule cannot see: 2 dp, 6 dp, 1 dp. | `UnreadTopicsBadge.kt:41`, `AccountLabel.kt:30` (`extraSmall / 2`), `PasscodeEntryParts.kt:250` (`medium / 2` = 6 dp), `ProfileStoriesItems.kt:168`, `SharedMediaRows.kt:109` | Add `spacing.extraExtraSmall = 2.dp`; replace the 6 dp case with 4 or 8. |
| SP-03 | Medium | code, needs device | The playback-speed chip turns off the minimum touch target and adds none back, although its KDoc promises a 48 dp target. A 32 dp chip is below the 48 dp minimum. | `feature/chat/.../content/SpeedChip.kt:61` (`LocalMinimumInteractiveComponentSize provides Dp.Unspecified`), KDoc at `:33-36` | Wrap it in the existing `Modifier.touchTarget(...)` (`feature/chat/ui/TouchTarget.kt`), as the other small bubble controls do. |
| SP-04 | Medium | code | Nested radius reused: the welcome preview bubble has the same 28 dp corners as the panel around it, 12 dp in. Material's rule is inner = outer − padding. | `feature/profile/.../welcome/WelcomeMessageCard.kt:205` (panel `extraLarge`, padding `medium`) and `:231` (bubble `extraLarge`) | Bubble on `shapes.large` (28 − 12 = 16). |
| SP-05 | Medium | code | Same in the profile color preview: 28 dp inside 28 dp with 16 dp padding. | `feature/settings/.../profilecolor/ProfileColorScreen.kt:121` and `:143` | Inner block on `shapes.medium` (28 − 16 = 12). |
| SP-06 | Low | sweep | Theme mode card: ring 20 dp, sample 4 dp in on 12 dp corners (rule gives 16). | `feature/settings/.../ThemeModeCards.kt:115,156-160` | Inner clip on `shapes.large`. |
| SP-07 | Medium | sweep, needs device | The two-line pinned-message bar is a full pill holding text. At 150–200% font scale the bar grows and its radius grows with it, pushing text into the corner arc. | `feature/chat/.../pinned/PinnedMessagesBar.kt:111-115` (`clip(CircleShape)`, start padding 12 dp) | Cap the corner at `shapes.extraLarge` (28 dp), or raise the start padding to `spacing.large`. Check at 200%. |
| SP-08 | Medium | sweep | Seven hand-built dialogs (`BasicAlertDialog`) disagree with each other: 24 dp padding in two, 16 dp in three; `headlineSmall` title in one, `titleLargeEmphasized` in the others; one builds its own surface; none sets Material's 280–560 dp width. | `ComposerDialogs.kt:70-80`, `StickerDialogs.kt:79`, `ChatNoteDialog.kt:83`, `ProfileNoteDialog.kt:~98`, `RenameTagDialog.kt:103-104` | One shared dialog surface in `core:ui`: `sizeIn(minWidth = 280.dp, maxWidth = sizes.contentMaxWidth)`, 24 dp padding, `AlertDialogDefaults` shape and color, one title style. |
| SP-09 | Medium | sweep | Cards of the same kind use three radii: default `medium` (12), `large` (16) and `extraLarge` (28), sometimes in the same list. | 12: `NotificationPrompt.kt:145`, `RestorePrompt.kt:102`, `ContactSyncItems.kt:127`, `SponsoredMessageCard.kt:80`. 16: `ProfileStranger.kt:49`. 28: `FeedPostCard.kt:93`, `CatchUpCard.kt:84`, `SettingsCards.kt:51` and six more | Decide one rule in §4 (suggestion: `extraLarge` for hero cards, `large` for inline prompts) and apply it to the four default-shape cards. |
| SP-10 | Medium | sweep | Several screens keep the 16 dp compact margin on medium and wider windows, where Material asks for 24 dp. | `AuthProgressScreen.kt:30`, `QrScannerScreen.kt:311,361`, `feature/media/.../PageBar.kt:48`, `StoryLiveNotice.kt:63`, `PasscodeEntry.kt:193`, `core/ui/.../EmptyState.kt:62`, `CountryPickerSheet.kt:115,150` | Use `windowMargin()`. |
| SP-11 | Low | sweep | Two sources of truth for the compact/medium breakpoint: a literal 600 dp and the window size class. | `core/ui/.../WindowMargin.kt:25,39` against `feature/auth/.../AuthWindowLayout.kt:70-72` | `authHorizontalMargin()` calls `windowMargin()`; replace the literal with the size-class bound. |
| SP-12 | Low | sweep | Off-grid size tokens. | `PingogramSizes.kt`: `passcodeDot = 14.dp`, `recordingDot = 10.dp`, `waveformBarWidth = 3.dp`, `pinnedIndicator = 3.dp` | 12 or 16, 8 or 12, and 4 for the indicator (as `pollBar` already is). |
| SP-13 | Low | sweep | Tokens reused for unrelated roles: `composerField` as the height of the pinned bar, chat search and story views pill; `pinnedIndicator` for story and catch-up progress; `avatarRing` as a theme card's selection ring. | `PinnedMessagesBar.kt:113`, `ChatSearchBars.kt:174`, `StoryViewsPill.kt:45`, `StoryChrome.kt:249`, `CatchUpProgress.kt:40`, `ThemeModeCards.kt:123` | Add named aliases that point at the same values, so retuning one does not move the others. |
| SP-14 | Low | sweep | A 12 dp icon inside a 16 dp badge is below Material's 18 dp minimum icon size. | `badgeIcon = 12.dp` at `UnreadTopicsBadge.kt:47`, `PinnedCardItem.kt:168` | Raise the badge to 20 dp with an 18 dp icon, or use text. |
| SP-15 | Low | sweep | Three icon buttons override the shape and lose the pressed morph. | `FeedScreen.kt:209`, `VideoCenterControls.kt:60`, `MessageDocument.kt:154` | `IconButtonDefaults.shapes(shape = …, pressedShape = …)`. |
| SP-16 | Low | sweep | Glance widget buttons are 40 dp. | `ConversationWidgetContent.kt:329`, `UnreadCounterContent.kt:220` | Make the clickable row 48 dp. |
| SP-17 | Low | code | `docs/DESIGN_SYSTEM.md` §4 says every avatar but a forum's is a circle; §13.2 and `AvatarShape.kt` give groups, channels, Saved Messages and communities their own polygons, and the phone shows those. | `core/ui/.../component/AvatarShape.kt:24-27,119-122`; device screenshot of the chat list | Correct §4 so the doc and the code agree. |
| SP-18 | Low | device | The contacts-sync card squeezes its text into a narrow column: the title wraps to 3 lines and the body to 5, beside a button and a close icon, at font scale 1.08 on a 431 dp wide window. | Contacts tab on the phone; `feature/contacts/.../ContactSyncItems.kt` | Put the action below the text at compact width, or let the text take the full width with the button on its own row. |
| SP-19 | Low | device | On Privacy and security the "Security" rows have icon circles and the "Privacy" rows have none, so row content starts at two different insets on one page. | Device screenshot; settings page code | Decide per page: icons on all groups or none (§13.10 says a page's groups take category colors in turn). |

### 2.3 Documented deviations from Material (re-confirm, not defects)

- Dense top app bar at 56 dp; Material says to keep the default bar height.
- Floating navigation bar at 56 dp with its own pill pattern (§6.1); Material's toolbars are 64 dp. On the phone
  the unselected destinations show a label and no icon; Material's navigation items always carry an icon.
- Round FABs (`NewChatButton.kt:109,209`, `JumpToBottomButton.kt:247`); Material 3 FABs are rounded squares.
- Reply quotes and link previews at `medium` (12) inside `extraLarge` bubbles with 12 dp padding; the nesting
  rule gives 16.
- Chat list pane resting at 360 dp at every width and a 412 dp third pane; Material gives 412 for the list pane
  on large windows and 400 for a side sheet.
- `TabHeader` is a custom two-row bar; material3 now ships `LargeFlexibleTopAppBar`, which the app does not use.
- Trailing chevrons on settings rows (seen on the phone). Material lists do not use disclosure chevrons; Pixel
  settings have none. If this is not an owner decision, drop them.

---

## 3. Typography: Google Sans Flex

### 3.1 How it is implemented today

All 30 styles are built in `core/ui/.../theme/Type.kt` from material3's own tokens, so every size and line
height matches Material exactly. Each style gets its own `FontFamily` with these axes:

| Axis | Value | Note |
|---|---|---|
| `wght` | 400 or 500 (the token weight); emphasized = +100 | emphasized titles and labels are 600 |
| `opsz` | the style's size in sp | set on every style |
| `ROND` | 0; 100 on all 15 emphasized styles | |
| `GRAD` | 0; 25 with high contrast | same in light and dark |
| `wdth` | 100; 115 and 80 in the wide and condensed display styles | |
| `slnt` | 0; −10 for the italic font of each family | true slant, no synthesis |
| Tracking | 0; 0.1 sp on `bodySmall`, `labelMedium`, `labelSmall` | Material's tokens go up to 0.5 sp |

The bundled file's axes, read from its `fvar` table: `opsz` 6–144 (default 18), `wdth` 25–151, `wght` 1–1000,
`GRAD` 0–100, `ROND` 0–100, `slnt` −10–0. The Google Fonts build of the family has no `GRAD` axis; the bundled
file (from the GitHub release) does.

Done well: `opsz` on every style; a real italic through `slnt`; `FontSynthesis.None`; bold spans resolve to a
registered weight; the system "Bold text" setting is added once, not twice; typefaces are cached per process;
`tnum` on `labelSmall` and verification codes; high-contrast grade does not reflow text.

### 3.2 Findings

| ID | Sev. | Check | Finding | Evidence | Recommendation |
|---|---|---|---|---|---|
| TY-01 | High | code (font parsed) | **The font has no Cyrillic and no Greek.** The file holds 682 glyphs and 535 code points: Latin, Latin Extended, Vietnamese. Cyrillic 0, Greek 1, Arabic 0; no ₽, no →. This is the upstream font, not a subsetting mistake: Google Fonts lists its subsets as latin, latin-ext, vietnamese, math, symbols and a few minority scripts. Russian, Ukrainian, Bulgarian, Serbian, Kazakh and Greek text therefore renders entirely in the system font, which ignores `opsz` and `ROND`. A Latin name inside a Russian line switches fonts mid-line. | `core/ui/src/main/res/font/google_sans_flex.ttf`; `docs/DESIGN_SYSTEM.md:254` names only CJK, Arabic, Devanagari and emoji as fallbacks | State it in §3.2. Then decide the look for those languages on purpose: see TY-02, and add screenshot tests for ru, uk, el, ar, hi, th, zh. |
| TY-02 | Medium | code | **Tracking is tuned for Google Sans Flex but also applied to fallback text.** Tracking was set to 0 because the font's optical-size axis already spaces small text. Fallback text (Roboto, Noto) has no such axis, so Cyrillic, Greek, Arabic and CJK users get Roboto with none of Material's tracking: `bodyLarge` at 0 instead of 0.5 sp, `labelSmall` at 0.1 instead of 0.5 sp. | `Type.kt:154-158,210-228` | When the app language's script is not covered by the font, build the typography with Material's token tracking. `pingogramTypography` already caches per key, so a "script covered" flag is one more key. |
| TY-03 | Medium | code | Emphasized `titleMedium`, `titleSmall` and all labels are 600; Material's emphasized tokens make them Bold (700). The visible cost: an unread chat title (`titleMediumEmphasized`, 600) differs from a read one (`titleMedium`, 500) by only 100. | `Type.kt:165` (`EMPHASIS_WEIGHT = 100`); documented in `DESIGN_SYSTEM.md:239-240` | See the recommended configuration below: 700 at 14 sp and above, 600 at 11–12 sp. |
| TY-04 | Medium | sweep | **Emphasized styles are used as the default.** `labelLargeEmphasized` appears 185 times against 132 for `labelLarge`; `titleLargeEmphasized` 108 against 23; `titleSmallEmphasized` 58 against 12. Material says emphasized marks the exception (selection, primary action, headline) and is not a replacement scale. §3.3 itself limits `labelLargeEmphasized` to filled buttons. | counts over `feature/`, `app/`, `core/` production sources | Review the `labelLargeEmphasized` and `titleLargeEmphasized` call sites; keep emphasis for the primary action, selected, unread and active states, and screen titles. |
| TY-05 | Medium | code | **Optical size ignores the font scale.** `opsz` is the size in sp, but the text is drawn at sp × the system font scale. At 200% a 14 sp label is drawn 28 dp tall with the 14-point cut, which is wider and sturdier than the font intends at that size. Material's rule is to match optical size to the rendered size. | `Type.kt:246` (`opticalSize = fontSize.value`) | Derive `opsz` from the rendered size (sp × font scale, rounded to a few steps so the typeface cache stays small). `pingogramMessageText` already re-derives `opsz` for the chat text size setting; this is the same idea. |
| TY-06 | Medium | code, needs device | Line heights are fixed at Material's values with `Trim.None`. Fallback scripts with tall marks (Thai, Devanagari, Arabic) need about 1.4–1.6 em; `bodyMedium` 20/14, `bodySmall` 16/12 and `labelSmall` 16/11 may crowd a second line. | `Type.kt:268`; `DESIGN_SYSTEM.md:257-258` already tracks this | Test two-line chat previews and bubble meta in Thai and Hindi. If they crowd, raise the line height for user content in those scripts. |
| TY-07 | Medium | device | The wide display width (`wdth` 115) is in use for tab and page titles. "Privacy and security" nearly fills a 431 dp window in the expanded header; a longer title, a translation or a larger font scale will wrap or truncate. Material warns against wide styles in tight space such as a top app bar. | `Type.kt:130` (`WIDE_WIDTH = 115f`); device screenshots of Settings and Privacy and security | Keep 115 for short tab titles; use about 105–108 for page titles and the collapsed bar, or step the width down when the title does not fit. |
| TY-08 | Medium | sweep | Glance widgets use the system font with their own sizes and `FontWeight.Bold` / `Medium`. | `app/.../widget/ConversationWidgetContent.kt:148,164-167,344-346`, `RecentChatsWidgetContent.kt:150,280-282`, `UnreadCounterContent.kt:80,224-226`, `QuickComposeWidget.kt:171,191` | Glance cannot use the bundled font, so this is a platform limit. Read the sizes from the Material tokens and say so in §3. |
| TY-09 | Medium | sweep | One span uses `FontWeight.Bold` directly; the rest of the formatted-text code uses the style's registered bold weight. In an emphasized style the family holds a single weight, so this "bold" is not bolder. | `core/ui/.../text/TextBlocks.kt:173` against `FormattedTextStyles.kt:44` | Use the shared `boldWeight`. |
| TY-10 | Low | sweep | Tabular figures are applied ad hoc in about 40 places and the `"tnum"` constant is redefined in at least 9 files. | e.g. `RecentCallRow.kt:131`, `CallScreen.kt:796`, `PositionChip.kt:34`, `SpeedChip.kt:66` | One `TextStyle.tabular()` helper in `core:ui`. |
| TY-11 | Low | code | The message-text cache is keyed by a float scale with no eviction; each scale makes up to four typefaces kept for the process. | `Type.kt:60` | Confirm the setting is stepped; if it is a free slider, round the scale. |
| TY-12 | Low | code | No dark-theme grade. Material suggests a negative grade in dark to offset light-on-dark text looking heavier; this font's `GRAD` starts at 0, so it cannot go negative. | `Type.kt:168-170`; `DESIGN_SYSTEM.md:189-190` | Documented and correct for this font. Optional experiment below. |
| TY-13 | Low | code | Stale comment says `minSdk 24`; the build sets 26. | `gradle/libs.versions.toml:14`, `build-logic/.../KotlinAndroid.kt:22` | Fix the comment. |

### 3.3 Recommended configuration

Sizes and line heights stay Material's. **Bold** marks a change from today. Items marked *judgment* are design
advice, not Material values.

| Style group | Size / line height | wght | opsz | ROND | GRAD | wdth | Tracking |
|---|---|---|---|---|---|---|---|
| display L / M / S | 57/64 · 45/52 · 36/44 | 400 | **rendered size** | 0 | 0 | 100 | 0 (**−0.2 sp on displayLarge**, Material's value) |
| headline L / M / S | 32/40 · 28/36 · 24/32 | 400 | **rendered size** | 0 | 0 | 100 | 0 |
| titleLarge | 22/28 | 400 | **rendered size** | 0 | 0 | 100 | 0 |
| titleMedium / titleSmall | 16/24 · 14/20 | 500 | **rendered size** | 0 | 0 | 100 | 0 |
| body L / M / S | 16/24 · 14/20 · 12/16 | 400 | **rendered size** | 0 | 0 | 100 | 0 · 0 · 0.1 sp |
| label L / M / S | 14/20 · 12/16 · 11/16 | 500 | **rendered size** | 0 | 0 | 100 | 0 · 0.1 · 0.1 sp |
| display, headline, titleLarge emphasized | as base | 500 | **rendered size** | 100 | 0 | 100; **105–108 for page titles in bars** instead of 115 | 0 |
| titleMedium / titleSmall emphasized | as base | **700** (Material: Bold) | **rendered size** | 100 | 0 | 100 | 0 |
| body L / M / S emphasized | as base | 500 | **rendered size** | **0** (*judgment*) | 0 | 100 | 0 · 0 · 0.1 sp |
| labelLarge emphasized | 14/20 | **700** (Material: Bold) | **rendered size** | 100 | 0 | 100 | 0 |
| labelMedium / labelSmall emphasized | 12/16 · 11/16 | 600 (keep) | **rendered size** | 100 | 0 | 100 | **0.2 sp** (*judgment*) |
| High contrast | | | | | 25 (keep) | | |
| Languages the font does not cover | | | | | | | **Material's token tracking** (TY-02) |

Why each change:

- **`opsz` = rendered size** (TY-05): Material's rule for the optical size axis. Within the file's 6–144 range.
- **700 for emphasized titles and `labelLarge`** (TY-03): Material's token weight, and it makes unread against
  read, and a primary button against a tonal one, clearly different. At 11–12 sp Material also warns that heavy
  weight at small sizes hurts readability, and `opsz` 11–12 is already a sturdier cut, so 600 stays there.
- **`ROND` 0 on emphasized body** (*judgment*): `ROND` changes letter shapes. On headlines, titles and buttons
  that is the Expressive character; inside running text it makes emphasis look like a different font.
- **Tracking 0.2 sp on small emphasized labels** (*judgment*): heavier strokes at 11–12 sp close up the counters;
  Material's own emphasized tokens keep 0.5 sp there.
- **Narrower wide titles** (TY-07): from the phone.
- Not recommended: changing sizes or line heights; a global `wdth` below 100; a light-theme grade.

Optional experiment (*judgment*, low priority): since `GRAD` cannot go negative, dark theme could lower body
`wght` by about 20 (380 / 480) to offset halation. It changes advance widths slightly, so compare screenshots
before deciding.

---

## 4. Motion physics

### 4.1 Consistency re-audit

**Result: no regression.** Every `animate*AsState`, `animateTo`, `AnimatedVisibility`, `AnimatedContent` and
`animateItem` found in production code takes a scheme spec or a `core:ui` helper. There is no literal `tween`,
`spring` or easing in any feature module, no `Crossfade` or `animateContentSize` without a spec, no View
animators, no raw `Vibrator`. All 104 `animateItem` calls go through the shared helper. The only `tween`s left
are the illustration loops (ADR 0046) and the predictive-back progress curve, both in `core/ui/theme/Motion.kt`.
Every item of `docs/plans/motion-expressive-plan.md` is merged or closed by decision. The spring values in
androidx match Material's: spatial 0.6/800 (fast), 0.8/380 (default), 0.8/200 (slow); effects 1.0 damping at
3800 / 1600 / 800.

What is still inconsistent (all new since the first audit unless noted):

| ID | Sev. | Check | Finding | Evidence | Recommendation |
|---|---|---|---|---|---|
| MO-01 | Medium | code | A full-screen destination (stories viewer, QR scanner, Mini Apps) fades out on `defaultEffectsSpec`. Decision Q-02: fades leave on `fastEffectsSpec` everywhere. | `app/.../navigation/PingogramNavHost.kt:197` | `fadeOut(motionScheme.fastEffectsSpec())`. |
| MO-02 | Low | code | The lock screen fades out on `defaultEffectsSpec`. | `app/.../ui/LockableApp.kt:38` | Same. |
| MO-03 | Low | code | The auth flood-wait bar fades out on `defaultEffectsSpec`; sibling banners use fast. | `feature/auth/.../components/AuthBars.kt:228` | Use the shared shrink-out helper. |
| MO-04 | Low | sweep | The birthday suggestion card swaps with a default fade-out. | `core/ui/.../component/BirthdaySuggestionCard.kt:197` | `stateCrossfade(motion)`. |
| MO-05 | Low | sweep | Seven small pops fade in on `fastEffectsSpec`, against Q-02's "fades come in on default, everywhere". Material's speed-by-size rule supports the code. | `NewChatButton.kt:227,269`, `ChatListHeaderButtons.kt:163`, `Composer.kt:527`, `JumpToBottomButton.kt:72,237`, `SpeedChip.kt:51`, `MotionTransitions.kt:76` | Keep the code; amend Q-02 to "default, fast for small pops". |
| MO-06 | Medium | code | The message selection toolbar and the in-chat search bar exit on `fastSpatialSpec`; they enter on default. Q-01 allows a fast exit only for sticker suggestions and the floating navigation bar. | `feature/chat/.../MessageSelectionToolbar.kt:130`, `search/ChatSearchSlots.kt:71` | `slideOutVertically(defaultSpatialSpec())`, or add both to Q-01's list. |
| MO-07 | Medium | code | Swiping a pager settles on Compose's default fling, while taps and keys on the same pagers use `defaultSpatialSpec`. No `flingBehavior` is passed anywhere in the repo. | `StoryViewerScreen.kt:193`, `MediaViewerScreen.kt:342`, `StoryComposeScreen.kt:106` | `PagerDefaults.flingBehavior(state, snapAnimationSpec = motionScheme.defaultSpatialSpec())`. |
| MO-08 | Medium | code | Two reorder drags settle from zero velocity, so a flicked drop starts from rest. `ListReorderState` tracks velocity and passes it. | `feature/chat/.../attach/PollFormOptions.kt:343`, `feature/media/.../storypost/PickStrip.kt:151` against `core/ui/.../ListReorderState.kt:137-139` | Track velocity and pass it to `settle`, or move both onto `ListReorderState`. |
| MO-09 | Medium | sweep | Five different rules decide whether a swipe commits: 15% of height or 1.5 heights/s (media dismiss); 30% of width plus a 0.15 s projection (folders); a third of the width plus projection (catch-up); a spline-decay projection (call slider); distance only (swipe to reply). | `DismissState.kt:94-107`, `FolderSwipe.kt:179,201`, `CatchUpSwipeState.kt:73`, `CallScreen.kt:967,1150`, `SwipeToReply.kt` | One `core:ui` helper with one projection time and a positional fraction per gesture size (*judgment*: Material publishes no thresholds). |
| MO-10 | Medium | sweep | Six visible state changes use a plain `BackHandler`, so the back gesture previews nothing. Q-08 asks for step-backs to preview. | `app/.../ui/DockedFeedOrList.kt:20`, `feed/FeedSearch.kt:74`, `bookmarks/BookmarksScreen.kt:177`, `BookmarkTagsScreen.kt:82`, `catchup/CatchUpReplyField.kt:60`, `story/StoryPage.kt:134` | `PredictiveBackHandler` with `predictiveBackScale`, as `SelectionBack.kt` and `ComposerPanelState.kt:432` do. |
| MO-11 | Medium | sweep | Lint blind spots in `PingogramMotionDefault`: `Animatable.animateTo(target)` with no spec, `animateScrollToItem`, `rememberSplineBasedDecay`, pager `flingBehavior`, `updateTransition`, `Modifier.animateBounds`, plain `BackHandler`. `core:ui` gets the literals check only. | `build-logic/detekt-rules/.../PingogramMotionDefault.kt` | Add the missing call names and a `BackHandler` allow-list. |
| MO-12 | Low | sweep, needs device | Indeterminate `LoadingIndicator` and wavy indicators rely on Compose's behavior when the animator scale is 0, not on `isReducedMotion()`. | `AiResultCard.kt:109`, `BookmarkSheet.kt:118`, `BotButtonDialogs.kt:177,285`, `AuthComponents.kt:279,355` and others | Check on a phone with animations off; if they spin, use the existing pausable variant. |

Recommended mapping, so every case has one answer:

| Interaction | Spring | Speed |
|---|---|---|
| Screen push and pop, pane moves, bars and banners growing or shrinking, selection toolbar, in-chat search | spatial | default |
| Full-screen container transform: in / back | spatial | slow / default |
| Chips, FAB pops, checks, badges, press feedback, chevron turns | spatial | fast |
| Pager settle, by swipe or tap; drag and reorder release (with release velocity) | spatial | default |
| Fades in | effects | default; fast for small pops |
| Fades out | effects | fast, always |
| Color changes, progress values | effects | default |
| Typing dots, reaction toggles | effects | fast |

### 4.2 Missing motion

Places where a visible state changes in one frame and Material 3 Expressive would animate it. This is separate
from §4.1: nothing here uses a wrong spec; there is no animation at all. 55 sites were found, all new (the first
audit's items M-001 to M-126 are closed and were used as the baseline). Owner decisions that keep something
still (Q-09, Q-11, Q-12, Q-13, Q-15, Q-20, Q-21, Q-23, Q-24, Q-25, custom emoji, spoilers) were skipped.

Fix pattern, used throughout: a swap of equal size takes `StateCrossfade` on the effects springs (default in,
fast out); a swap that changes size adds a size transform on `defaultSpatialSpec`; a small thing appearing takes
`popIn` / `popOut` (fast spatial plus effects); a color change takes `animateColorProducer`, read in the draw
phase; a list takes the shared `animateItem` helper.

**Highest visibility (daily use)**

| ID | Check | What changes instantly | Evidence | Fix |
|---|---|---|---|---|
| MM-01 | code | The conversation body: loading → messages, empty, error, not found. | `feature/chat/.../ui/ChatScreen.kt:478` (plain `when (state.content)`) | `StateCrossfade` keyed on the content kind; keep the list state outside it. |
| MM-02 | code | A sent message's status: clock → one check → two checks, and its tint when read. §5 names "send confirmation" as an effects-fast animation. | `feature/chat/.../ui/BubbleMeta.kt:226-243`, tint at `:109,222` | Crossfade the icon on the fast effects spring; animate the tint. |
| MM-03 | code | The composer area: Join, Start, Unavailable, input, or nothing. Joining a channel replaces a pill with the whole composer in one frame, and the list inset jumps. | `feature/chat/.../composer/Composer.kt:171` (`if (composer == Hidden) return`), `:178-253` | Crossfade with a size transform on `defaultSpatialSpec`; grow and shrink for the hidden case. |
| MM-04 | code | Chat list unread badges: appear, disappear, change number, recolor on mute, swap with the pin. The most frequently changing element in the app. | `feature/chats/.../ui/ChatMeta.kt:104-135` | `popIn` / `popOut` for presence, a number roll for the count (fast spatial), animated colors. Check `docs/PERFORMANCE.md` §4 before enabling per row. |
| MM-05 | sweep | The chat row's outgoing status icon, and its preview line switching between typing, draft, message and failed. | `ChatMeta.kt:81-92`; `PreviewText.kt:45-60` | Same helper as MM-02; a fast crossfade for the preview kind. |
| MM-06 | code | The chat list body: loading → empty → error → content. | `feature/chats/.../ui/ChatListScreen.kt:356-386` | `StateCrossfade`. |
| MM-07 | sweep | Folder tab unread badges appear and vanish, and the tab's width jumps. | `feature/chats/.../ui/FolderTabs.kt:299-322` | `popIn` / `popOut` and a number roll. |

**Conversation content**

| ID | Check | What changes instantly | Evidence |
|---|---|---|---|
| MM-08 | code | Play ↔ pause icon on voice and music bubbles. | `content/MediaControls.kt:48` |
| MM-09 | sweep | A document's download control: download, pause, resume, done; the size text switching to "x of y". | `content/MessageDocument.kt:100-112,133-139` |
| MM-10 | sweep | Photo and video download button: icon swap, progress ring appearing. | `content/UploadProgress.kt:112-125` |
| MM-11 | sweep | A checklist item: ring → spinner → check, strikethrough, dimmed text, completer's avatar. A custom check that lost the Material checkbox's own animation. | `content/MessageChecklist.kt:176-249` |
| MM-12 | sweep | Voice transcript: "Transcribing…" → text → failed, and "Show more"; the bubble resizes in one frame. | `transcription/TranscriptViews.kt:135-139,250-266` |
| MM-13 | sweep | A reaction badge's count, and a removed badge (Q-12 decided only "added"; removal needs an owner decision). | `ui/BubbleParts.kt:~195-205` |
| MM-14 | sweep | The unlistened dot on a voice note; the selection check's icon and tint (its scale does animate); the quiz "Correct / Wrong" tag. | `MessageVoiceNote.kt:137`; `MessageSelectionToolbar.kt:~211-222`; `PollParts.kt:196` |
| MM-15 | sweep | In-chat search status: "Searching…" → "1 of 7" → "2 of 7". | `search/SearchBarParts.kt:134-155` |
| MM-16 | sweep | Recording pause and resume: icon and timer color. | `voice/RecordingBar.kt:221,248,285` |
| MM-17 | sweep | Older / newer page loader: error ↔ loading. | `ui/ChatStates.kt:34-49` |

**Lists without item animation** (rows jump when one is added, removed or filtered)

| ID | Check | Where | Evidence |
|---|---|---|---|
| MM-18 | code | Bookmarks: cards and filter chips. The tags page next to it does animate. | `bookmarks/BookmarksScreen.kt:249,275` |
| MM-19 | sweep | Pinned-messages filter chips. | `pinned/PinnedPageList.kt:151` |
| MM-20 | sweep | Contacts "Online now" row, where people come and go constantly; its count. | `feature/contacts/.../ContactsHeaderParts.kt:~240-254` |
| MM-21 | sweep | Six searchable picker sheets in Settings: rows pop as the query narrows. | `FocusChatsParts.kt:175`, `FolderPickerSheet.kt:119,125,142`, `LockedChatsScreen.kt:277`, `PrivacyExceptionsScreen.kt:231`, `ChatsShownFirstScreen.kt:239`, `KeywordAlertsParts.kt:406` |

**Screen-level loading, empty and error swaps**

| ID | Check | Where | Evidence |
|---|---|---|---|
| MM-22 | code | About 29 settings pages swap loading → loaded or failed with a plain `when`; 6 pages already crossfade. | 36 `SettingsLoading(` sites, e.g. `ActiveSessionsScreen.kt:110-124`, `BlockedUsersScreen.kt:106`, `PrivacySecurityScreen.kt`; model: `lockedchats/LockedChatsScreen.kt:117-122` |
| MM-23 | sweep | Global search body: hint ↔ no results ↔ results, while typing. | `feature/chats/.../SearchScreen.kt:388-440` |
| MM-24 | sweep | Drafts, Mentions, Unanswered, New chat, Feed, Archive settings. | `DraftsScreen.kt:77`, `MentionsScreen.kt:83`, `UnansweredScreen.kt:79`, `NewChatScreen.kt:147` |
| MM-25 | sweep | Contacts tab, Birthdays, members, statistics, community, recent actions, recent calls. | `ContactsScreen.kt:255-268`, `BirthdaysScreen.kt:87`, `ChatMembersScreen.kt:154`, `StatisticsScreen.kt:98`, `RecentCallsScreen.kt:182` |

One shared wrapper that crossfades a page body by state kind would close MM-22 to MM-25 in one change.

**Selection, toggles and small state**

| ID | Check | What changes instantly | Evidence |
|---|---|---|---|
| MM-26 | sweep | A picked row in a picker: shape and fill snap while its avatar morphs. | `feature/settings/.../PickerParts.kt:186-203`, `KeywordAlertsParts.kt:408` |
| MM-27 | sweep | Toggle icons that swap at once: mute in the chat menu, video mute, torch, hold, screen sharing, birthday reminder, password visibility, the `CheckSwitch` thumb icon. | `ChatTopBarMenu.kt:208`, `VideoCenterControls.kt:112`, `QrScannerScreen.kt:270`, `CallMoreMenu.kt:90`, `ScreenSharing.kt:65`, `BirthdaysScreen.kt:218`, `AuthTextFields.kt:150`, `core/ui/.../CheckSwitch.kt:38-44` |
| MM-28 | sweep | Field error text under about 15 text fields appears with a layout jump; material3 does not animate the supporting slot. | `AuthTextFields.kt:70,114`, `LoginEmailScreen.kt:220,266`, `EditProxyScreen.kt:347,385`, `TwoStepVerificationFields.kt:63,89`, `PhoneNumberFields.kt:142` |
| MM-29 | sweep | Profile: mute pill icon and label; online ↔ last seen text and color; block label color. | `feature/profile/.../ProfileSections.kt:92-103,392-394`, `ProfileTopBar.kt:273` |
| MM-30 | sweep | Group call: a speaker's name and mic color (the ring does animate); call quality tint. | `GroupCallScreen.kt:679,703`, `GroupCallTiles.kt:181`, `CallScreen.kt:783` |
| MM-31 | sweep | Wallpaper thumbnail outline; a reminder's done state; viewer toolbar action ↔ progress. | `WallpaperGridItems.kt:180`, `RemindersScreen.kt:199-229`, `MediaToolbar.kt:312-345` |
| MM-32 | sweep | The feed reaction bar popup has no enter or exit; feed poll bars are plain linear indicators that show their value at once. | `feed/FeedReactionBar.kt:42-47`, `feed/FeedPostMedia.kt:200-206` |
| MM-33 | sweep | Bookmarks: top bar ↔ search bar is a plain `if`. | `bookmarks/BookmarksScreen.kt:185-189` |

One `core:ui` helper that crossfades a toggle's two icons on the fast effects spring would close MM-27.

**Navigation and container transforms**

| ID | Check | Gap | Evidence |
|---|---|---|---|
| MM-34 | sweep | A thumbnail grows into the media viewer only from chat bubbles. From the profile's shared-media grid, link previews, search and pinned lists the viewer opens with no shared bounds. | `sharedMediaBounds` is used only in `MediaAlbum.kt:103`, `PollParts.kt:84`, `MessageContentBody.kt:208`, `RichMedia.kt:74`; `ProfileNavigation.kt:46,95` |
| MM-35 | sweep | A story ring opens the stories viewer as a plain overlay. Not covered by §5; needs an owner decision. | `SessionNavigation.kt:33-42`, `ChatsTabNavigation.kt:69` |

**Buttons without the pressed shape morph**

| ID | Check | Gap | Evidence |
|---|---|---|---|
| MM-36 | sweep | Eight icon buttons without `shapes`, the composer's reply/edit bar close being the most visible. | `ComposerBarRow.kt:104`, `MessageSelectionToolbar.kt:99`, `ReactionPicker.kt:121`, `MediaControls.kt:51`, `UploadProgress.kt:117`, `ForwardBottomSheet.kt:235`, `SavedTagsScreen.kt:118`, `MakeStickerScreen.kt:130` |
| MM-37 | sweep | About 12 buttons outside dialogs without `shapes`. | `SearchResults.kt:363`, `FeedPostCard.kt:226`, `FeedScreen.kt:375`, `FeedFilterSheet.kt:98,120`, `WallpaperPageScreen.kt:147,215`, `BackupScreen.kt:166` |
| MM-38 | sweep | About 38 dialog text buttons use the plain overload. Lowest priority. | e.g. `DeleteMessagesAlert.kt:73,86`, `ComposerDialogs.kt:101-104`, `MiniAppDialogs.kt:43,72` |
| MM-39 | sweep | Four switch rows give no toggle haptic (§5 lists `ToggleOn` / `ToggleOff` for switches). | `FeedFilterSheet.kt:79`, `CatchUpDone.kt:262`, `CommunityAddChatsSheet.kt:230`, `WelcomeMessagesScreen.kt:270` |

**To check on a phone:** a link preview arriving after the bubble is drawn; an edited message growing; translate ↔
original; account switching; an inline bot button while it waits; folder tabs when a badge disappears; whether
a `ListItem` row's default press morph shows.

### 4.3 Predictive back

Every back path was inventoried in code, and the gesture was held mid-way on the phone on six surfaces
(left and right edge on a settings page; a tab; the root; a conversation; the media viewer; the attach sheet).

**Verdict: the plumbing is good, the look of the page preview should change, and five things need fixing.**

**What is right**

- `enableOnBackInvokedCallback` is on for the whole app, and nothing at the root holds an always-on handler, so
  the system's back-to-home preview works (confirmed on the phone).
- All three `NavHost`s (app, chats extra pane, settings pane) set the same predictive pair, with no per-destination
  override, and a committed gesture continues the same transition, so nothing jumps on release.
- Five `PredictiveBackHandler` sites cover the custom surfaces, and three of them are shared helpers:
  `SelectionBack` (4 users), `SeekableSteps` (12 step flows) and the viewers' `PredictiveBackDismiss`. Cancel is
  handled correctly in all but one (PB-02).
- Sheets use material3's own predictive back; the lock screen cannot be bypassed.

**How each surface previews today**

| Surface | During the gesture | Seen on the phone |
|---|---|---|
| Pushed pages, tab → Chats (all `NavHost` pops) | the leaving screen scales toward 90% and fades on `slowEffectsSpec`; the destination is static at full opacity | Both screens are visible through each other, text over text (PB-01) |
| Conversation over the chat list (phones) | scales along the back curve and fades linearly to 50% | The same double exposure |
| Media and stories viewer | the picture scales to 90% and stays opaque; the backdrop fades | Picture is clean; the viewer's bar and toolbar overlap the chat's bar and composer |
| Bottom sheets | material3's own: shrinks toward the bottom | Works as Material intends |
| Selection mode, in-chat search, message menu | scale to 90% from the center | not tested |
| Emoji panel, bot keyboard | height shrinks to 90% | not tested |
| Step flows (login and 11 others) | the step's own transition, seeked | not tested |
| Dialogs, menus | none (platform behavior) | |
| Leaving the app | the system's: the window stays opaque, rounds its corners and moves toward the swipe | Works |

| ID | Sev. | Check | Finding | Evidence | Recommendation |
|---|---|---|---|---|---|
| PB-01 | High | device, code | **The page preview is a see-through double exposure.** While the finger is down, the leaving screen is about half transparent over a fully drawn destination. Two screens of text overlap for as long as the gesture is held, on every pushed page, on tab back and on the conversation. This is the documented design (§5: "scales to 90% … and fades on `slowEffectsSpec` over the destination"), but it defeats the purpose of the preview, which is to show where back leads. Android's own preview (seen at the root) keeps the leaving surface opaque. | `core/ui/.../theme/Motion.kt:94-96` (`scaleOut(…) + fadeOut(slowEffectsSpec())`); `CoveringPanes.kt:176-186` (alpha `1 − 0.5 × progress`); phone captures of Settings → Privacy and security, Settings tab → Chats, and a conversation | Keep the leaving screen opaque while the gesture is held; let it only scale (and clip to rounded corners), so the destination shows around it, not through it. Fade or slide it away after the release. Two ways are given below. |
| PB-02 | High | code | **A cancelled back gesture on a conversation snaps back.** `cancelBack()` only clears the progress, so the cover jumps to full size in one frame. §5.1 Q-22 and every other surface animate the return. | `core/ui/.../component/CoveringPanesState.kt:135-137` | Animate the progress to 0 on `defaultSpatialSpec` before clearing it, as `PredictiveBackDismiss` does. |
| PB-03 | Medium | code | **On a committed gesture, the selection toolbar, in-chat search bar and message menu spring back to full size while they exit.** The `finally` block resets the scale after a commit as well as after a cancel. | `core/ui/.../component/SelectionBack.kt:29-36` | Reset only on cancel; on commit hold the scale until the exit ends, as the media viewer does. |
| PB-04 | Medium | code | **Two always-on handlers block the preview.** The Mini App and the New channel steps consume every back, so the page preview never plays even when back simply leaves. | `feature/miniapp/.../MiniAppScreenRoute.kt:80` (`BackHandler { … }`), `feature/chats/.../create/CreateChatSteps.kt:120,148` | Enable the Mini App's handler only while the page has its own back step or asks to confirm closing; let navigation handle the plain close. |
| PB-05 | Medium | code | Ten plain `BackHandler`s change something visible with no preview: the six of MO-10, plus Mini App, the two New channel steps and Edit profile (the last one opens a discard dialog, which is fine). | list in MO-10 and PB-04 | `SelectionBack` or `SeekableSteps`, the helpers that already exist. |
| PB-06 | Medium | code | **Five different returns after a cancel:** a snap (conversation), `fastSpatialSpec` (selection), `defaultSpatialSpec` (panels, viewers), `defaultEffectsSpec` (step flows), and Navigation's own. The spatial ones overshoot past full size. | `SelectionBack.kt:27`, `ComposerPanelState.kt:432-441`, `DismissState.kt:199-216`, `SeekableSteps.kt:49` | One rule: scale returns on `defaultSpatialSpec`, fades on `defaultEffectsSpec`. |
| PB-07 | Medium | code, device | **Nothing follows the swipe edge and no corner rounds.** No code reads `swipeEdge`; every preview scales about its center, identically from the left and the right edge (confirmed on the phone). Material's guidance is that the surface detaches from the screen edge and scales in the direction of the gesture, with rounded corners. | no `swipeEdge` / `BackEventCompat` in production code; `Motion.kt:111-116` | See "full" option below. |
| PB-08 | Low | code | Reduced motion is honored by step flows and composer panels only; selection, viewers, the conversation cover and pages still scale. | `isReducedMotion()` only in `SeekableSteps.kt:54`, `ComposerPanelState.kt:430` | One rule for all: with animations off, no preview, commit only (as Q-19 says for login). |
| PB-09 | Low | code | Button back and gesture back look different on pages: shared axis X by button, scale by gesture; tabs: fade-through by button, scale by gesture. Intentional, but worth a line in §5. | `PingogramNavHost.kt:186-199` | Document it. |
| PB-10 | Low | code | Six files import `BackHandler` and never use it; `docs/ARCHITECTURE.md:1333-1335` still describes three handler sites. | `RenameTagDialog`, `SavedTagChips`, `StoryBottomBar`, `StoryChrome`, `StoryPageParts`, `TwoStepVerificationSteps` | Remove the imports; update the doc to name the helpers. |
| PB-11 | Low | device | In the viewer's preview, the viewer's top bar and toolbar stay drawn over the chat's bar and composer as the backdrop fades. | phone capture of the media viewer | Fade the viewer's chrome out with the gesture, ahead of the backdrop. |

**Recommended change to the page preview (PB-01, PB-07)**

*Small (keeps Navigation's seeking):* in `predictiveBackPopExit`, scale only while the gesture is in its usual
range, and move the fade to the end of the transition: an alpha curve that stays at 1 until about 70% of the
progress, defined once in `core/ui/theme/Motion.kt` beside the existing back-progress curve. Give the leaving
screen an opaque background and a rounded clip (`extraLarge`) while it is scaled. Do the same in
`coverMotion`: alpha 1 during the gesture. This removes the double exposure with a few lines.

*Full (matches the system's preview, design judgment):* build page back like the conversation cover, with a
`PredictiveBackHandler` that reads `BackEventCompat.swipeEdge`: the leaving screen stays opaque, scales to 90%
with its pivot on the far edge, shifts a few dp toward the swipe, and rounds its corners; the destination sits
under a light scrim that clears as the gesture advances; on release the screen leaves on `defaultSpatialSpec`
and the scrim on `fastEffectsSpec`. Then the app's preview and the system's back-to-home preview look like one
family, and right-to-left layouts mirror for free.

**To check on a phone:** commit a selection-mode back and watch the toolbar (PB-03); a Mini App back (PB-04);
sheets opened as dialog destinations (forward, share); 3-button navigation; animations off; back while Edit
profile is saving; the stories viewer with its reactions open.

### 4.4 Opening and closing a photo in a chat

Measured on the phone (release build, 120 Hz, frame budget 8.3 ms) with `dumpsys gfxinfo framestats`, on five
still photos in Saved Messages over a wallpaper: a large photo, a tall one partly under the pinned bar, a
mid-size one and two album tiles, 2 to 3 runs each. Tap to open, back key to close.

**Verdict: the lag is real and it has three fixed places.** The middle of the transform is smooth. The frames
are lost in the first quarter second of both directions, on the first frame of the close, and on one frame at
the end of the open.

| Where | What was measured | Thread |
|---|---|---|
| First 250 ms of the **open** | 10 to 17 of about 27 frames over 12 ms; worst 19 to 54 ms; up to 9 of 30 frames never shown | Render thread: 14 to 28 ms a frame; main thread under 1 ms |
| First frame of the **close** | 24 to 47 ms in every run; 12 to 27 ms of it recording draw commands | Main thread |
| Next 250 ms of the **close** | 11 to 20 frames over 12 ms; worst 28 to 95 ms; on the tall photo only 18 to 22 of 30 frames shown | Render thread: 13 to 72 ms |
| 250 to 700 ms, both directions | smooth; in half of the runs every frame is under 8.3 ms, in the others every frame is at 9 to 12 ms | |
| About 780 ms into the **open** (the settle) | two frames of 15 to 27 ms; 7 to 16 ms composing, 4 to 8 ms drawing | Main thread |
| Last frame of the **close** | 14 to 23 ms; 6 to 12 ms composing | Main thread |

Per-run totals: 1 to 8 janky frames in 90 to 130 (1 to 7%), 99th percentile 15 to 40 ms opening and 23 to 77 ms
closing. An album tile is the mildest case; the tall photo and the large photo are the worst. Whole-run
percentages hide the problem, because the bad frames come together at the moment the eye follows the picture.

The architecture is already careful: the viewer is an overlay in the same window, composed hidden before it
comes in, with one page, no bottom bar and no video surface until the enter settles; the decode is capped at
2048 px; the chat below is not placed while the viewer covers it. What follows is what is left.

| ID | Sev. | Check | Finding | Evidence | Recommendation |
|---|---|---|---|---|---|
| MV-01 | High | device, code | **Both sides of the shared photo fade as plain alpha layers while they move.** The transform passes `fadeIn` / `fadeOut` to `sharedBounds`; a layer with alpha below 1 is drawn into an offscreen buffer first, and each side also carries a path clip. The overlay itself already avoids this with `ModulateAlpha`, the shared content does not. The slow render-thread frames fill exactly the fade's window (about the first 200 to 250 ms) in both directions and stop when it ends, which is what this cause predicts. Not proven without a trace. | `core/ui/.../transition/SharedMedia.kt:381-382`; `OverlayNavigator.kt:256-266` (the overlay's own fix); table rows 1 and 3 | Pass `EnterTransition.None` / `ExitTransition.None` and fade in the draw phase with `compositingStrategy = ModulateAlpha`. For a photo, the viewer's side can stay at alpha 1 and only the bubble's side fade, since both show the same picture at the start. |
| MV-02 | High | device, code | **The whole conversation is placed and drawn again in the first frame of the close.** While the viewer covers it the chat is measured but not placed; when back is pressed, all of it is placed and its draw commands recorded in the same frame in which the photo starts to shrink. | `core/ui/.../navigation/OverlayCover.kt:36,71-75`; `OverlayNavigator.kt:191`; table row 2 | Place the chat one frame before the exit starts: on back, flip `shownInFull`, wait a frame (`withFrameNanos`), then start the transition. For a drag or a back gesture, place it when the gesture begins. |
| MV-03 | Medium | code | **The clip is a generic path with a boolean operation in every frame, on both sides.** With a viewport, `getClipPath` intersects the rounded rectangle with the viewport rectangle through `Path.op` each frame, even when the viewport contains the bounds and cuts nothing. The result is no longer a rounded rectangle, so the renderer falls back to a clip mask. The tall photo under the pinned bar, where the cut is real, was the worst case measured. | `SharedMedia.kt:535-541` | Return the rounded rectangle unchanged when the cut contains the bounds. When it trims, build one rounded rectangle on the intersected bounds instead of `Path.op`. |
| MV-04 | Medium | device, code | **Everything deferred to the settle lands in one frame.** The bottom bar, two neighbour pages with their image requests and (for video) the surface all compose in the frame after the spring ends, the same frame in which the chat stops being placed. | `feature/media/.../MediaViewerScreen.kt:124,305,346`; `core/ui/.../transition/EnterSettled.kt:21`; table row 5 | Spread it over three frames: bar, then neighbours, then surface. Enqueue the neighbours' image requests first and compose the pages a frame later. |
| MV-05 | Medium | code | **The conversation keeps animating under the transform.** `OverlayHost` does not provide `LocalAnimationsPaused`, so stickers, custom emoji, GIFs and typing dots below keep invalidating until the viewer is fully in, and again from the first frame of the close. | providers only in `CoverTeardown.kt:99`, `CoveringPanes.kt:136`, `MessageLift.kt:154` | Provide it around `below()` while an overlay is on the back stack or in transit. |
| MV-06 | Medium | code, device (one run) | **The full-size decode arrives in the middle of the open.** It is requested at first composition and finishes inside the 800 ms spring: a recomposition (the preview layer leaves) and a texture upload of up to about 12 MB during the transform. One run showed a 10 ms composition frame at 345 ms. | `feature/media/.../MediaPage.kt:277-311` | Hold the enter until the full image has drawn once (`PostponeOverlayEnter` already exists, with its timeout), or upload it before the first transform frame. Costs a short delay after the tap. |
| MV-07 | Medium | code | **The image cache holds two screens.** A 2048 px decode plus two neighbours can evict the chat's own bubbles, which then decode again during the close. One close run had a 34 ms render-thread frame at 357 ms, consistent with a re-upload. | `app/.../di/ImageLoaderModule.kt:110,138` (`SCREENS_KEPT = 2`); `MediaImages.kt:128-147` | Decode at fitted screen size until the first zoom, or keep the viewer's bitmaps out of the shared cache. A memory-budget decision (`docs/PERFORMANCE.md` §4). |
| MV-08 | Low | code | The viewer's side is re-measured in every frame (`RemeasureToBounds`). Chosen on purpose, and cheap for a photo: the main thread stays under 1 ms through the transform. | `SharedMedia.kt:346` | Leave it unless a trace says otherwise. |
| MV-09 | Low | code | `SharedTransitionLayout` wraps the whole app, so every layout under it also runs a lookahead pass. Not measurable here. | `app/.../PingogramApp.kt:216-218` | Known cost; revisit only if a trace shows lookahead dominating. |
| MV-10 | Medium | code | **The benchmark cannot see most of this.** `OpenMediaBenchmark` presses back before the enter settles (`overlayEnterCount` is 0 in the baseline), measures open and close as one, and has no budget. Its baseline already records a rough run: CPU frame time P90 20 ms, P99 45 ms, 58 of 153 frames over 32 ms. | `benchmark/baselines/galaxy-s24-ultra.json:179-200`; no `OpenMedia*` key in `benchmark/budgets.json` | Let the journey wait for the settle, report enter and exit separately, and set a budget from the first accepted run. A budget change is the owner's. |

**Order of work:** MV-03 and MV-05 (a few lines each, almost no risk), then MV-01 (the largest expected gain),
MV-02, MV-04, MV-06, and MV-10 so the gain is measured and kept. Before MV-01, one Perfetto recording with the
repo's own `tools/perfetto/media-viewer` script confirms whether the render-thread time is offscreen layers,
clip masks or texture upload.

**Also seen:** with a GIF the frames after the close arrive every 25 to 33 ms; that is the GIF's own playback
restarting, not the transform. Phone Link or another accessibility or mirroring service adds work to every
frame (`docs/PERFORMANCE.md`); it was not checked whether one was active during these runs.

---

## 5. Nativeness

### 5.1 What already feels native

Edge-to-edge with correct system-bar icons; predictive back; the splash screen API; a themed (monochrome) icon;
per-app language; dynamic color and the system contrast setting; the "Bold text" setting; `MessagingStyle`
notifications with people, long-lived shortcuts, direct reply and mark-as-read; `CallStyle` with Telecom; Live
Updates for transfers; Direct Share targets; the photo picker with no storage permission; picture-in-picture
with auto-enter; Quick Settings tiles; list-detail panes with a navigation rail; right-click menus, focus rings
and drag and drop; OTP and passkey autofill; no toasts (42 snackbar hosts, zero `Toast.makeText`); stretch
overscroll untouched. Every "custom" component checked (`CheckSwitch`, `PingogramBottomSheet`, `RoundBackButton`,
`TabHeader`, the navigation bar) wraps the material3 composable, so ripple, semantics and focus are kept.

### 5.2 Findings

Each "absent" below was confirmed by a repository-wide search that returned no production match.

| ID | Sev. | Finding | Evidence | What a native app does | Recommendation |
|---|---|---|---|---|---|
| NA-01 | High | Voice messages and music stop when the app is backgrounded. No `MediaSession` anywhere. | `feature/chat/.../player/ExoAudioPlayer.kt:39-40` says so; `REQUIREMENTS.md:404` | Playback continues with the screen off; lock-screen and shade controls; the Android 13 output switcher; headset buttons. | A Media3 `MediaSessionService`. It needs a foreground-service permission in the manifest, so it is an owner decision. |
| NA-02 | Medium | No notification bubbles, although `REQUIREMENTS.md:203` lists them as opt-in. The notification already has what bubbles need (messaging style, long-lived shortcut, locus id). | no `BubbleMetadata` in the repo; `ConversationNotificationBuilder.kt:56-88` | Conversations can float as bubbles. | `NotificationCompat.BubbleMetadata` plus a resizable, embeddable activity (manifest change: owner decision). |
| NA-03 | Medium | The composer accepts no image, GIF or sticker from the keyboard or clipboard. | no `contentReceiver` / `ReceiveContent` in the repo; `ComposerField.kt` | Gboard GIFs and stickers and pasted images land in the message. | `Modifier.contentReceiver` on the field, routed to the existing attach preview. |
| NA-04 | Medium | Copied text is never marked sensitive, so private invite links and secret-chat text show in the clipboard preview. | `ChatRoute.kt:761-763`, `ProfileRoute.kt:306`; no `IS_SENSITIVE` in the repo | Sensitive copies are masked in the Android 13+ clipboard overlay. | Add a `sensitive` flag to the copy helper that sets `ClipDescription.EXTRA_IS_SENSITIVE`. |
| NA-05 | Medium | Web links leave the app for the browser; no Custom Tabs. | `core/ui/.../link/AppUriHandler.kt`, `LinkOpener.kt`; no `androidx.browser` in the catalog | Links open in a Custom Tab over the chat; back returns to the same scroll position. | `androidx.browser` with the app's colors, behind a setting (a Custom Tab shares the browser's profile). New dependency: owner decision. |
| NA-06 | Medium | The four widgets show no preview in the widget picker. | `app/src/main/res/xml/*_widget_info.xml` have no `previewLayout` or `previewImage`; no `providePreview` | The picker shows what the widget looks like. | `previewLayout` (Android 12+) and Glance generated previews (Android 15+), fed from `core:demo` data. |
| NA-07 | Low | No "Add to home screen" for a chat, and no in-app widget pinning. | no `requestPinShortcut` / `requestPinAppWidget` | A chat can be pinned to the launcher. | `ShortcutManagerCompat.requestPinShortcut` with the conversation shortcut that already exists. |
| NA-08 | Low (Medium on tablets) | No keyboard-shortcut list (Meta + /) and few shortcuts: find, link, send, Escape, media keys. | no `onProvideKeyboardShortcuts` | Large-screen apps publish their shortcuts. | Publish a `KeyboardShortcutGroup`; add new chat, search, settings and back. |
| NA-09 | Low–Medium | Selecting text in a message takes two long presses: the first lifts the message into the menu, the second starts selection. | `feature/chat/.../MessageActionsMenu.kt:104-110,178-211` | A long press on text selects a word. | Keep the menu (owner decision), and add a visible "Select text" action in it. |
| NA-10 | Low | No fold posture handling beyond hinge avoidance in the pane scaffold. | no `FoldingFeature` / `windowPosture` | Calls and video move controls to the lower half in tabletop posture. | Read the window posture in the call screen and the media viewer. |
| NA-11 | Low | If the user has revoked full-screen notifications (Android 14), calls fall back to heads-up and nothing leads the user to the setting. | `CallNotifications.kt:147-152`; no `ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT` | A settings row opens the system page. | Show a row in call or notification settings when `canUseFullScreenIntent()` is false. |
| NA-12 | Low | Four list-type icons do not mirror in right-to-left layouts. | `core/ui/src/main/res/drawable/ic_format_list_bulleted.xml`, `ic_checklist.xml`, `ic_sort.xml`, `ic_call_log.xml` lack `autoMirrored` | Material Symbols mirror these. | Add `android:autoMirrored="true"`. Transport icons correctly stay unmirrored. |
| NA-13 | Low | No scrollbar or fast scroller outside Contacts. | only `feature/contacts/.../FastScrollIndex.kt` | Long lists show a draggable thumb. | A draw-phase scrollbar on the chat list and the message list. |
| NA-14 | Low | Tooltip coverage looks partial: about 61 tooltip sites against about 180 icon buttons. Shared wrappers may close part of the gap. | counts only; not verified per site | Icon-only buttons show their label on long press and hover. | A lint check that an icon button sits in a `TooltipBox`. |

### 5.3 Deliberate looks that cost some native feel

Owner decisions, each built on material3 parts: the floating, blurred message menu (which costs NA-09); check and
close icons on every switch; the tonal circle back button and large collapsing titles; the rounded content sheet
under each top bar; sheets where Android would often use a menu (72 sheet call sites); press without ripple on
message bubbles; text-only unselected destinations in the navigation bar; trailing chevrons on settings rows.

---

## 6. Color

### 6.1 What is right

- All 48 `ColorScheme` roles are generated for 14 palettes × light and dark × three contrast levels, and CI
  regenerates and compares the file.
- No literal color in any feature module; no `colorResource`, no hex strings in Kotlin, no tonal-elevation
  overlays, no `onSurface.copy(alpha = 0.6f)`-style secondary text.
- `outline` is used for control boundaries, `outlineVariant` for dividers; avatars use container roles, never the
  fixed roles; the fixed roles are used once, where a fixed look is the point (the encryption key image).
- Extra colors (online, categories, sender hues) are harmonized toward `primary`, and links are underlined, so
  they never depend on color alone.
- A theme change cross-fades all roles in Oklab on the effects spring.

### 6.2 Measured contrast (WCAG, hex values from the generated `Color.kt`)

| Pair | Foreground / background | Ratio | Result | Scheme |
|---|---|---|---|---|
| Incoming bubble text | `#181B25` / `#E6E7F5` | 14.0 | pass | Pingogram light |
| Outgoing bubble text | `#003FA4` / `#DAE1FF` | 7.2 | pass | Pingogram light |
| Link in outgoing bubble | `#0055D6` / `#DAE1FF` | 4.95 | pass, barely | Pingogram light |
| Unread badge | `#FFFFFF` / `#0055D6` | 6.4 | pass | Pingogram light |
| Incoming bubble text | `#E0E2EF` / `#181B25` | 13.3 | pass | Pingogram dark |
| Link in outgoing bubble | `#B3C5FF` / `#003FA4` | 5.5 | pass | Pingogram dark |
| Muted badge fill on a selected row | `#DFE2F2` / `#E2DFFF` | 1.00 | fill invisible | Pingogram light |
| Muted badge fill on a selected row | `#434654` / `#444465` | 1.01 | fill invisible | Pingogram dark |
| Incoming bubble against the page | `#0B0E17` / `#000000` | 1.09 | container nearly invisible | Pingogram AMOLED |
| Incoming bubble against the page | `#000000` / `#000000` | 1.00 | container invisible | AMOLED, high contrast |
| `primary` or `tertiary` text on a selected row | about `#003081` / `#6A6A8D` | 2.3 | fail | every theme, medium contrast |
| Same, standard contrast | | 4.0 (Coral), 4.96 (Pingogram) | Coral under 4.5 | standard |
| `error` text on a selected row | | 4.0 (Coral), 4.4 (Monochrome) | under 4.5 | standard |
| Feed media label | `#2D303A` / 64% black scrim | about 1.0–1.9 | fail | Pingogram dark |
| `online` status text | `#006E1C` / `#E0E2EF` | 3.8 | under 4.5 | Pingogram light, high contrast |
| Notification accent on a dark shade | `#2156C4` / about `#1F1F1F` | 2.5 | needs device | static |

Sender names, error text on incoming bubbles and snackbars were at least 5.2:1 at standard contrast in all 14
themes, light, dark and AMOLED.

### 6.3 Findings

| ID | Sev. | Check | Finding | Evidence | Recommendation |
|---|---|---|---|---|---|
| CO-01 | High | code | **Feed media labels are unreadable in dark theme.** The "+N" album label, the play glyph and the duration use `inverseOnSurface`, which is a dark tone in dark theme, on the dark `mediaOverlay`. The intended pair exists and switches by theme. | `feature/chats/.../feed/FeedPostMedia.kt:103,120`; `PingogramColors.kt:145` (`onMediaOverlay = if (dark) onSurface else inverseOnSurface`) | Use `MaterialTheme.pingogramColors.onMediaOverlay` at both sites. |
| CO-02 | Medium | code | **AMOLED erases the incoming bubble.** The shift sets `surfaceContainerLow` to the old `surfaceContainerLowest`, and the dark incoming bubble is `surfaceContainerLow`: 1.09:1 against black at standard contrast, 1.00:1 at high contrast. Bubbles have no border. Text stays readable; the shape disappears, worst for high-contrast users. | `ColorScheme.kt:119-129`; `PingogramColors.kt:113` | With AMOLED, put the incoming bubble on `surfaceContainer` (one step up), or draw an `outlineVariant` stroke at medium and high contrast. |
| CO-03 | Medium | code | Row preview accents are not selection-aware: typing in `primary`, "Draft" in `tertiary`, a failed send in `error`, the read check in `primary`, all on `secondaryContainer` when the row is selected or open. About 2.3:1 at medium contrast in every theme. | `feature/chats/.../PreviewText.kt:47,52,58`, `ChatMeta.kt:83` | On a selected or open row use `onSecondaryContainer` for these. |
| CO-04 | Medium | code | The muted unread badge is `surfaceVariant`, a role Material's current role set no longer uses for containers, and it disappears on a selected row (1.00:1). One badge already special-cases this in a comment; the others do not. | `ChatMeta.kt:104`, `TopicRow.kt:296`, `CommunityEntryRow.kt:189`; `ChatListTopBar.kt:325` | `surfaceContainerHighest` / `onSurfaceVariant` for muted; on a selected row switch to `secondary` / `onSecondary`. Update §2.2. |
| CO-05 | Medium | code | The unread divider's label is `primary` text with `outlineVariant` lines, drawn straight on the conversation background, which may be any wallpaper. Date and service labels sit in a pill. | `feature/chat/.../ChatPills.kt:184-197` | Put the label in the same `surfaceContainerHighest` pill as the date. |
| CO-06 | Medium | sweep | Links and mentions in bubbles are accepted at 3:1, the threshold for graphics; text needs 4.5:1. No generated theme sits between 3 and 4.5 today, but a wallpaper-derived scheme could. | `PingogramColors.kt:269-271`; `PingogramColorsTest.kt:149` | Gate link and mention text at 4.5:1; keep 3:1 for waveforms. Extend the test to wallpaper seeds. |
| CO-07 | Medium | sweep | When `primary` fails that check (medium and high contrast, Monochrome, Coral), links and mentions take the body text color. Links stay underlined; mentions have no other cue. | `PingogramColors.kt:272`; `BubbleTheme.kt:153-154` | Pick a tone from the container's palette that reaches 4.5:1, or give mentions a weight change. |
| CO-08 | Medium | needs device | The dynamic scheme is rebuilt on every configuration change (`remember(context, configuration, …)`). If `ColorScheme` has no structural equality in this material3 version, each rotation or resize restarts a cross-fade between identical colors and recomposes every color reader. Not verified. | `core/ui/.../theme/ColorScheme.kt:36-39`; `ColorSchemeTransition.kt:35,59` | Trace a rotation with dynamic color on. If it fades, cache the dynamic scheme by its palette values. |
| CO-09 | Medium | sweep | Generated and wallpaper themes use the 2021 color algorithm (material-color-utilities 0.4.0 and its Kotlin port); Android 16's dynamic colors use the 2025 algorithm, with different tone mapping. Generated themes therefore look slightly different from the system's Material You. | `tools/theme/package.json:11`; `mcu/DynamicColor.kt:18`; sampled tones match 2021 | Record the choice in an ADR; consider the 2025 spec for the non-brand themes. |
| CO-10 | Medium | code | Inverted pairs: an on-role as the fill and a container role as the content. Contrast holds, but Material's rule is that container roles are fills and on-roles are content. | `feature/settings/.../home/AccountCard.kt:228-231`, `SettingsCards.kt:64-67,127-142`, `PrivacyDataCards.kt:125-129` | `primary` / `onPrimary` for these buttons and circles on a `primaryContainer` card. |
| CO-11 | Low | sweep | `outlineVariant` carries state in four places (a seen story ring, inactive pinned-bar segments, two progress tracks); it is 1.6–2:1 against the surface. | `StoryRings.kt:186`, `PinnedMessagesBar.kt:272`, `AuthBars.kt:191`, `MessageVideoNote.kt:113` | `outline` for rings and segments; `secondaryContainer` for tracks. |
| CO-12 | Low | sweep | `online` green is not adjusted for the contrast level and is used as text: 3.8:1 at high contrast in light theme. | `PingogramColors.kt:112`; `ChatTitle.kt:218` | Darker tones at medium and high contrast, as the category colors already do. |
| CO-13 | Low | sweep, needs device | The notification accent is one static blue with no night variant: about 2.5:1 on a dark shade. | `core/notifications/src/main/res/values/colors.xml` | Add `values-night` with the dark `primary` (`#B3C5FF`). |
| CO-14 | Low | sweep, needs device | On Android 12–13 the splash background (system neutral tones 99 / 10) does not match the app's first frame (tones 98 / 6). | `app/src/main/res/values-v31/splash_colors.xml`; `DynamicColorScheme.kt:176,230` | Check on a 12 or 13 device; align if the step is visible. |
| CO-15 | Low | sweep | The default theme's splash colors are copied by hand and no test ties them to the generated scheme (they match today). | `app/src/main/res/values/colors.xml` | A unit test comparing them to the generated `background`. |
| CO-16 | Low | sweep | The QR scanner frame is `primaryFixed` (a near-white tone), which can vanish over a bright page. | `feature/scanner/.../QrScannerScreen.kt:390` | A two-tone ring, or `onMediaOverlay` over a `mediaOverlay` stroke. |
| CO-17 | Low | sweep | Three hand-mixed tints where a role exists. | `LogOut.kt:66` (12% `error`), `ProfileNoteRow.kt:50` (8% `primary`), `CatchUpProgress.kt:35` (50% `primary`) | `errorContainer`, `primaryContainer` or `surfaceContainerHighest`, `secondaryContainer`. |
| CO-18 | Low | sweep | During a theme cross-fade the extended colors (harmonization, 16 sender-hue bubble sets) are recomputed every frame on the main thread. | `core/ui/.../theme/Theme.kt:80`; `WallpaperColorsTheme.kt:61-67` | Compute them for the target scheme and interpolate. Verify with a trace first. |
| CO-19 | Low | sweep | The "page color with AMOLED" rule is repeated in four modules. | `SettingsComponents.kt:74`, `ProfileComponents.kt:34,51`, `ArchiveSettingsParts.kt:72,82`, `ExportPage.kt:210` | One helper in `core:ui`. |
| CO-20 | Low | sweep | `ThemeContrastTest` does not cover pairs the app uses: bubble text, sender names, the muted badge, `online` as text, accents on `secondaryContainer`, bubble against page with AMOLED. | `core/ui/src/test/.../theme/ThemeContrastTest.kt:107-133` | Add them; CO-02, CO-03 and CO-04 would then fail in CI until fixed. |

### 6.4 Documented deviations (re-confirm, not defects)

- Brand theme on the Vibrant variant; wallpaper mode on the Content variant: allowed for static schemes.
- Incoming bubble on `surfaceContainerLow` in dark and `surfaceContainerHigh` in light: the bubble is about
  1.1:1 against the page without a wallpaper. Text is fine; the container is faint by choice.
- Unread badge in `primary`; Material's badge default is `error`. A sensible choice for a chat list.
- Navigation bar on `surfaceContainerHigh`, settings pages on `surfaceContainerHigh` with rows on `surface`.
- Media overlay at 64% and wallpaper bar washes at 75–88%, beside the documented 32% scrim. They are different
  jobs; say so in §2.2.
- Medium and high contrast with dynamic color on Android 12–13 and on Samsung fall back to the default theme,
  losing the wallpaper's hue. The Kotlin color port could build that scheme from the system accent instead.

---

## 7. Seen on the phone

Galaxy S24 Ultra, Android 17, dark theme, font scale 1.08, release build `0.0.0-dev` (it may be older than `main`).

| ID | Observation | Related |
|---|---|---|
| DV-01 | The Feed stayed on its skeleton with "Loading posts…" for more than a minute, with no progress, timeout message or retry. §5 says a loading indicator covers up to 5 s and progress is shown beyond. | Check on a current build. |
| DV-02 | Contacts-sync card: text squeezed to a narrow column (3-line title, 5-line body). | SP-18 |
| DV-03 | "Privacy and security" in the wide title style nearly fills the window width. | TY-07 |
| DV-04 | Privacy and security: one group with icon circles, the next without. | SP-19 |
| DV-05 | Avatars for groups, channels and Saved Messages are polygons, as §13.2 says and §4 denies. | SP-17 |
| DV-06 | Settings rows carry trailing chevrons; unselected navigation destinations have no icon. | §2.3, §5.3 |
| DV-07 | Chat list, Settings home, Contacts and a conversation over a wallpaper otherwise matched the design doc: segmented rows, connected button groups, floating bar, pill composer, legible bars over the wallpaper. | |
| DV-08 | Back gesture held mid-way on a settings page, a tab and a conversation: both screens show through each other. Same from the left and the right edge. | PB-01, PB-07 |
| DV-09 | Back gesture at the root and on the attach sheet: the system's and material3's own previews work. | §4.3 |
| DV-10 | Opening and closing five photos, frame by frame: see the table in §4.4. | MV-01 to MV-07 |

Not checked on the phone: light theme, AMOLED, medium and high contrast, 200% font scale, animations off,
TalkBack, right-to-left, a tablet or foldable, and Cyrillic text. Each needs a system or app setting changed.

---

## 8. Worth adding

Ideas beyond the defects above, most valuable first. Items that need a manifest permission or a new dependency
are owner decisions under `CLAUDE.md`.

**Platform**

1. Background audio with a media session (NA-01): the largest gap against any messenger.
2. Keyboard and clipboard images, GIFs and stickers in the composer (NA-03).
3. Notification bubbles, already promised by the requirements (NA-02).
4. Custom Tabs for links, behind a setting (NA-05).
5. Widget previews in the picker, and "Add to home screen" for a chat (NA-06, NA-07).
6. A keyboard-shortcut list and the common shortcuts for tablets and desktop windowing (NA-08).
7. Tabletop posture on foldables for calls and video (NA-10).
8. A "Select text" action in the message menu (NA-09).
9. A scrollbar with a draggable thumb on the chat list and in long conversations (NA-13).

**Type**

10. Per-script typography: Material's tracking where the font does not cover the script (TY-02), plus screenshot
    tests per script.
11. Optical size from the rendered size (TY-05).
12. A width step for long titles, so the wide style narrows before a title wraps (TY-07).

**Color**

13. The missing contrast pairs in `ThemeContrastTest` (CO-20), so color regressions fail in CI.
14. A night variant of the notification accent (CO-13).
15. Medium and high contrast built from the wallpaper's hue on Android 12–13 and Samsung (§6.4).

**Motion**

16. One swipe-commit helper and the pager fling on the scheme (MO-07, MO-09).
17. Predictive back on the six remaining state changes (MO-10).
18. The lint additions (MO-11, SP-01), so new code cannot drift.
19. A smooth photo open and close (MV-01 to MV-06), with a benchmark budget that keeps it (MV-10).
20. An opaque, edge-aware back preview that matches the system's (PB-01, PB-07).
21. The missing motion of §4.2, in the order given there.

**Consistency**

22. One dialog surface and one card-shape rule (SP-08, SP-09).
23. A loading state that changes after about 5 s (a message and a retry), starting with the Feed (DV-01).

---

## 9. Build

| ID | Sev. | Finding | Evidence | Recommendation |
|---|---|---|---|---|
| G-01 | Medium | `material3` is pinned to `1.5.0-rc01`. The release notes list `1.5.0` stable as of 2026-12-02 (and `1.6.0-alpha02`). Rule 7 asks for the latest stable. | `gradle/libs.versions.toml:86` | Move to `1.5.0` and drop the pre-release note in the catalog and `CHANGELOG.md`. Then re-check which APIs still need `@OptIn`. |
| G-02 | Low | `1.6.0-alpha02` adds `Shapes.full` and `Shapes.none`, and §5 already plans to move shared axis to material3's own transitions in 1.6. | release notes | Track for the 1.6 stable release. |

---

## 10. Not verified

- Anything marked "needs device" or "sweep" above.
- Rendering of fallback scripts, `GRAD` 25, and weight 900 with "Bold text" on.
- CO-08 (`ColorScheme` equality in material3 1.5) and CO-18 (per-frame cost): both need a trace.
- Wallpaper-derived schemes' contrast; category colors (covered by `ThemeContrastTest` at 3:1).
- Chat list row heights against Material's 56 / 72 / 88 dp list items; search bar, snackbar and menu geometry.
- Owner decisions Q-10, Q-13, Q-15, Q-16, Q-18 to Q-21 and Q-23 to Q-26: about 12 of the 26 motion decisions were
  re-checked in code.
- Haptics per interaction (only the absence of raw vibration was confirmed).
- 16 KB page alignment of the shipped native libraries (build settings and docs only).
- The `gms` manifest.
- §4.4: the causes are matched to the measured frames by timing and thread, not by a trace. MV-01, MV-03, MV-06
  and MV-07 need a Perfetto recording to be told apart. Videos, GIFs in the viewer, paging between photos, a
  drag-to-dismiss and a photo whose bubble has scrolled away were not measured.
- §4.3: the previews marked "not tested" in the surface table.
