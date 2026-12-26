# 0049. The chat list under the conversation

- Status: accepted (owner, 2026-12-02); steps 1–6 kept after step 7's re-measure, and step 8 added (owner,
  2026-12-04)
- Concerns `app` (the Chats tab, `ChatsListDetail`, the navigation that opens chats), `core:ui` (a pane layer that
  keeps what it covers composed), `docs/PERFORMANCE.md` §4 and the smoothness audit's finding F3
  (`docs/audit/smoothness-audit-2026-12.md`).

## Context

On compact windows a chat opened from the chat list is a destination of its own (`composable<ChatRoute>`,
`ChatNavigation.kt`), pushed on the shared axis X. Navigation keeps only the saved state of the entry below, so Back
composes the whole Chats tab again (header, folder tabs, story rings, the visible rows) in the first frame of the pop or
of the predictive back gesture (F3; `docs/PERFORMANCE.md` §4 says so). On the owner's Galaxy S24 Ultra the first frames
of Back take 26–47 ms on today's code, all of them missing their deadline (comments on #1187); the audit measured
close chat at P95/P99 18/40 ms against Telegram's 15/29. Trimming that first frame (deferring rings and tabs by a frame)
measured 23–42 ms, not clearly better, and was dropped. The owner chose (2026-12-02) to keep the chat list composed
under the conversation instead, the option the audit names ("host the compact conversation so the list stays composed,
as was done for the viewer").

What exists today:

- The media viewer is an overlay destination (`core:ui` `OverlayNavigator`, drawn by `OverlayHost` above the
  `NavHost`). The entry below stays STARTED and composed, and is measured but not placed once the overlay is opaque
  (`CoverBelow`). Navigation's saved back stack restores it.
- On expanded windows the Chats tab is a `NavigableListDetailPaneScaffold` (`ChatsListDetail.kt`): the conversation is
  its detail pane, beside the list, with predictive back through the pane navigator, and threads step inside the pane
  (`rememberSeekableSteps`). Links can already open a chat "beside the list" by writing a request to the Chats entry's
  `SavedStateHandle` (`ChatsPaneNavigation.kt`). On compact and medium windows (one pane) the pane opener pushes
  `ChatRoute` instead.
- Everything opened from a conversation (profile, chat info and its pages, pinned messages, scheduled messages, threads
  in one pane, Mini Apps, the story viewer) is a `NavHost` destination; sheets are dialogs; only the viewer is an
  overlay.
- Chats are opened from about twenty places: the list (through `ChatTap`, which reads the messages ahead, #1178/#1179),
  notifications, conversation shortcuts and widgets (`navigateToChatAboveList`, which pops to the start and pushes),
  links, share targets, search, contacts, archive, profile, reminders, locked chats, the viewer's "Show in chat", and
  the conversation itself (another chat, the next channel).

## Decision

1. **The conversation opened from the Chats tab is its detail pane on every width.** On one pane, compact and medium
   windows alike (owner, 2026-12-02), the pane is drawn **over** the list rather than instead of it: `ChatsListDetail`
   lays the scaffold, showing the list, under the conversation in a `core:ui` layer pair (`CoveringPanes`); on expanded
   windows nothing changes. On one pane the open chat is a saved value next to the scaffold, not a destination of its
   navigator: the scaffold shows only the navigator's current pane, so navigating it would take the list off the
   screen. That value survives process death, and every entry point that opens the pane sets it. The conversation is
   not an overlay destination: an overlay is drawn above the whole `NavHost`, so the profile, chat info, pinned
   messages and every other page pushed from a conversation would land under it, and the shell (which skips floating
   entries) would show the navigation bar over it. As a pane of the Chats destination, everything pushed from it is pushed above the Chats entry as today, and
   Back from those pages returns to the conversation with the list still under it.

2. **What covers what.**
   - `ChatTap` and the list's pane opener open the pane instead of pushing `ChatRoute` on one pane (the prefetch stays:
     the pane opens once the messages are ready, at most 150 ms).
   - Requests that today open "above the list" (notifications, conversation shortcuts, chat widgets, share targets, a
     link from outside the app) go to the Chats entry's pane, through the request `ChatsPaneNavigation` already writes
     for links beside the list, generalised to one pane. At a cold start, a chat known at launch (a notification's, a
     conversation shortcut's, a chat widget's, a Direct Share's, or one restored over the list) composes the list under
     it after the conversation's first frame, not with it nor only when Back starts, so the notification's open is not
     slower and its Back composes nothing either (owner, 2026-12-02). A link from another app keeps the list while
     TDLib resolves it, and its chat covers the list then: the chat is known only after that lookup and the link may
     not name one at all, so a list waiting for it would leave the screen blank for the whole lookup (owner,
     2026-12-04).
   - Chats opened from anywhere else (search, contacts, archive, profile, reminders, locked chats, a chat from a chat,
     the next channel, the viewer's "Show in chat") stay pushed `ChatRoute` destinations: Back from them goes where the
     user came from, and none has the list below it.
   - A thread or topic opened in the conversation steps inside the pane, as on expanded windows today.
   - The floating navigation bar hides while the pane covers the list (`PingogramApp` follows the Chats entry's pane
     state as it follows the screen entry now).

3. **Back stack, predictive back, restore.**
   - Back with the pane open closes the pane (clears the saved chat); a second Back leaves the Chats tab as today.
   - Predictive back is the conversation's own gesture: from its start the list is placed again and the conversation
     follows `predictiveBackPopExit` (90% and a fade on the slow effects spring) in a graphics layer, seeking with the
     gesture; a cancelled gesture covers the list again.
   - Process death restores the pane from its saved value (the chat id, and its place in the pane opener's saved
     state), with the list's saved scroll position under it; the conversation's view model is scoped to the pane, as
     in the expanded detail pane.
   - A width change keeps the open chat: compact → expanded shows it beside the list, expanded → compact over it,
     without a navigation (today a pushed chat stays pushed on expanded windows). `rememberChatBesideList` and
     `twoPanes` then read the same breakpoint. The conversation moves with all it holds, as movable content
     (`rememberPaneConversation`): its view models, the topics opened in it, what was picked, and the camera or picker
     it waits for. It leaves one place and takes the other in one recomposition, or Compose drops it. A recording ends
     up locked, as when the screen stops: never sent, lost or left running with nothing to stop it. One held for too
     short to send is thrown away.
   - Each opening of the pane has a number, saved with the open chat (`ChatOverList.opening`): moved content is keyed
     from its own root, so nothing else keeps the saved state of a closed conversation from the next one's.

4. **The covered list costs no work** while the pane fully covers it:
   - **Laid out, never drawn** (step 8, owner, 2026-12-04): the list layer stays measured and placed, with its drawing
     recorded, under a graphics layer at alpha 0, which RenderThread skips. Its semantics and focus are cleared, as
     `OverlayHost`'s covered screen. It is laid out and recorded again only when something in it changes. Its
     collections are stopped (below) and its endless animations hold still (`LocalAnimationsPaused`), so that is rare.
     They hold from the way in, so they take none of its frames, and on through the way out by the button too, and go
     on in its last frame, so nothing in the list renders its layer again while it fades in (the connection pill's
     indicator holds still meanwhile). After a back gesture
     they go on from its first frame, as the list shows at full alpha. Back's first frame then changes only the layer's
     alpha. Before, the list was neither measured nor placed. Back's
     first frame then laid out, placed and recorded the whole list again, making its layers anew: late in 9 of 10
     runs, `doFrame` median 7.4 ms (max 16.2).
   - **No updates**: the list layer gets its own `LifecycleOwner`, held at CREATED while covered (owner, 2026-12-02; not
     STARTED, which would keep it current at the cost of work under the conversation), so its
     `collectAsStateWithLifecycle` collections stop; the view models' `WhileSubscribed(5_000)` flows then stop their
     upstreams and keep their last value. The layer returns to STARTED from the frame Back starts (the gesture or the
     button), so the rows catch up while the conversation still covers most of the list.
   - **Memory kept**: the list's composition (the visible rows, about 12–20, and the lazy list's prefetched ones), the
     header, folder tabs and story rings, and the bitmaps Coil already caches. Since step 8 also the list's recorded
     drawing, which holds on to the bitmaps it draws. Expected a few MB of heap; measured, not assumed (see
     Measurement), against `docs/PERFORMANCE.md` §1's 120 MB PSS budget.

5. **Enter and Back.**
   - Enter: the conversation slides in over the list on the shared axis X values the push uses now (`defaultSpatialSpec`
     and the effects fade), and the list does the matching outgoing part, both in graphics layers, so nothing
     recomposes per frame; the list stops being placed once the pane is fully in.
   - Back: the list is already composed; Back places it, the conversation leaves on `predictiveBackPopExit` (gesture)
     or the pop of the shared axis X (button), and the list's rows do not move or recompose. Target: no frame of Back
     composes the Chats tab. The way out ends in the frame the conversation's alpha reaches 0 (its progress never goes
     below 0): the button's underdamped spring would otherwise overshoot and run on with nothing left to show.
   - Teardown (step 8, owner, 2026-12-04): the way back's last frame does not also dispose of the conversation. In that
     frame only its lifecycle stops, which ends what must end at once (TDLib closes the chat, playback pauses, the draft
     is saved, a recording locks and pauses, the typing indicator ends); it is no longer laid out, drawn, touched,
     focused or read out. From Back by the button its endless animations hold still (stickers, custom emoji, typing
     dots, loading indicators), and so do its inline GIFs from Back either way: they decode nothing more and keep
     their surfaces. So its layer, rendered in Back's first frame, is not drawn again in each frame of the way back.
     After a back gesture its endless animations hold only once it has left. The GIFs give their surfaces up in the
     frame after the way back's last one, a frame of their own before the teardown (step 8, part 3). Its composition is disposed of in a later frame, once no finger, scroll or fling has moved the list for
     two frames, and at most 3 s after the way back ended. A chat opened before then gets a new conversation; the old
     one is disposed of, never shown again. The `closeChat.teardown` trace section marks the disposal. Its view models
     are cleared (players, recorders and picked files released, automatic downloads cancelled) after that frame, never
     in it (step 8b): in a main-thread message of their own, at once if no Compose frame is due, else after the next
     frame, and at most 1 s later. The `chat.viewModels.clear` trace section marks it.

6. **`docs/PERFORMANCE.md` §4** changes its rule from "coming back from a pushed screen composes the tab anew" to
   name this exception, as it names the viewer's overlay; `docs/ARCHITECTURE.md` (Navigation) describes the Chats
   tab's covering pane.

## Steps (each PR under about 400 changed lines)

1. **This ADR** (docs only).
2. **Measure first**: a `closeChat` trace section (Back pressed or gesture committed, to the list's first drawn frame)
   and a `CloseChatBenchmark` (frame timing and the section, both compilation modes) on today's code, so the change is
   measured against a baseline. Budgets and baselines (`benchmark/budgets.json`, `benchmark/baselines/`) are the
   owner's: the PR proposes none, and the owner records the S24 baseline.
3. **`core:ui` `CoveringPanes`**: the layer pair, the covered layer's lifecycle and its no-measure, no-place state, the
   enter and seekable exit in graphics layers; unit and Robolectric tests (the covered layer composes once, is not
   measured or placed while covered, is CREATED while covered and STARTED from Back's first frame, takes no focus).
4. **The Chats tab on one pane**: `ChatsListDetail` uses it, `ChatTap` and the pane opener open the pane, the
   navigation bar hides; tests: Back composes nothing in the list (`RecompositionCounter`, as
   `MediaViewerTransitionTest`), no row moves, a second tap is ignored, the tab's saved state survives a configuration
   change.
5. **Entry points and restore**: notifications, shortcuts, widgets, share targets and outside links open the pane;
   process-death restore and width-change tests; the cold-start deferral of the list.
6. **Docs and clean-up**: `docs/PERFORMANCE.md` §4, `docs/ARCHITECTURE.md`, the pushed path's leftovers on one pane.
7. **Re-measure** on the S24 (below) and report; if the targets are not met, the steps are reverted rather than kept.
   Done (2026-12-04, "Step 7's results" below): the framestats targets were missed, and the owner kept steps 1–6 and
   added step 8 instead.
8. **Defer the conversation's teardown** past the exit's last frame, so that closing the conversation no longer lands
   on the way back's last frames (decision 5, Teardown); then re-measure the framestats on the S24 as in step 7. What
   runs there is read from step 7's saved traces first: trace sections name the conversation's disposal, and those
   still unnamed after the first re-measure (the route, the top bars, the composer, the emoji panel, the bars over
   the messages) are named too; `CloseChatBenchmark` measures `closeChat.teardown`.

## Measurement

- **The audit's framestats** on the S24 Ultra, non-debug build: `dumpsys gfxinfo reset`, open a chat from the list and
  Back with the button and with the gesture, five runs each, the frames of Back (today 26–47 ms, all missing their
  deadline). Success: Back's frames within their deadline in at least four of five runs, and close-chat P99 at or below
  Telegram's 29 ms.
- **`OpenChatBenchmark`**: `openChatSumMs` and its frame metrics no worse than 10% (`CLAUDE.md` rule 4c), as the list
  now stays under the opening conversation.
- **`CloseChatBenchmark`** (step 2): the `closeChat` section and frame timing against the step 2 baseline, idle and
  busy (below).
- **A busy case**: the same Back, framestats and `CloseChatBenchmark`, while messages arrive in other chats during the
  open conversation (a scripted sender, or a test account in active groups), so the covered list has updates to catch
  up on; the cost of that catch-up in Back's first frames is measured, not assumed, against the same deadlines.
- **Memory**: `ChatListIdleMemoryBenchmark`'s metrics (RssAnon, HeapSize) with a chat open over the list against the
  list alone, and `dumpsys meminfo` PSS within the 120 MB budget; the difference is reported in step 7.
- **By hand on the S24**: a notification's chat at a cold start opens no slower than before; the conversation over the
  list and Back from it with TalkBack, at 200% font scale and in landscape.

### Step 7's results (2026-12-04)

On the S24 Ultra, main at `902afd54f`, with the phone cooled:

- **Back's first frames: fixed.** The first frames after the button press take 11–25 ms, against 37–73 ms before.
- **`CloseChatBenchmark`**: `closeChatSumMs` is 17.8 ms against 46.8 ms with the baseline profile, and 22.5 ms against
  61.0 ms without. The before ran on a hot phone, so the size of the drop is not exact.
- **`OpenChatBenchmark`**: within 10%.
- **The audit's framestats: missed.** No case had a clean run (0 of 5 in every case), and close-chat P99 is 40–49 ms
  against 29 ms. The cause is a pair of slow frames at the end of the way back, about 216 ms after the button press,
  in 19 of 20 runs. Their draw phase takes under 1 ms: the main thread is busy outside a frame while the conversation
  closes. The same pair was there before the change.
- Not in these results: the busy case, memory and the checks by hand.

**Decision (owner, 2026-12-04): keep steps 1–6, and add step 8.** The slow frames that remain come from closing the
conversation, not from the list, and they were there before the change; the list under the conversation removed the
slow first frames it was made for. Step 8 moves the conversation's teardown past the exit's last frame and measures
again.

### Step 8's results (2026-12-04)

On the S24 Ultra, main at `5bfddaf05`, cooled, `CloseChatBenchmark` 10 + 10 iterations and step 7's framestats by hand:

- **The way back's last frame: fixed.** Its `doFrame` median is 0.7 ms (max 6.6), with 0 of 20 deadlines missed,
  against 29.7 ms and 20 of 20 before.
- **The teardown: still in a drawn frame.** It lands in the next frame drawn, about 367 ms after Back. In that frame,
  `closeChat.teardown` takes 16–21 ms and `doFrame` has a median of 23.0 ms with the baseline profile and 25.3 ms
  without compilation (max 32.3). The frame missed its deadline in 5 and 7 of 10 runs, and in every run by hand.
  - Stack sampling of that frame (130 samples) puts 72 in clearing view models. Most of those cancel collectors that
    resume inline on the main thread and unwind a `CancellationException` (38 samples).
  - Another 30 samples go to disposing subcompositions and 16 to removing nodes in `applyChanges`.
- **By hand: 0 of 5 clean runs**, both by the button and by the gesture. P99 is 30.1 ms (button) and 28.0 ms
  (gesture).
- **The first frame after Back** was late in 9 of 10 runs; its `doFrame` median is 7.4 ms (max 16.2). It lays out,
  places and re-records the whole list after skipping it while covered.
- **The spring's tail.** The button's exit spring (expressive default spatial: damping 0.8, stiffness 380) crosses 0
  at about 214 ms. That is where the conversation's alpha reaches 0, and where the teardown came before step 8. It then
  overshoots by about 1.5% and settles at about 350 ms. Frames 27–43 ran the animation, layout, re-recording and about
  3 ms of RenderThread each, with nothing visible changing except the list drifting under half a dp. They delayed the
  teardown by about 140 ms.
  - The way out now ends at the crossing (decision 5).
  - The gesture's spring (slow effects, damping 1) never crosses 0 and is unchanged.

Step 8 goes on in small PRs, in this order: end the spring's tail; keep the covered list's layout so that Back's first
frame only changes layer properties; take the teardown out of drawn frames (dispose of the composition in one frame,
and clear the view models in a main-thread message posted outside a frame).

- **The first frame after Back.** Stack sampling of that frame (16 samples, so only an indication) found 5 samples in
  placement (2 of them making a layer), 4 in recording the drawing, and 7 in composition. The covered list now stays
  laid out under an alpha of 0 (decision 4). Back's first frame lays out and records none of it, and makes none of its
  layers. While a conversation covers the list, messages in other chats compose nothing in it.
  - Not yet measured on the S24: Back's first frame, the memory of the kept drawing, and how often the covered list is
    recorded again.
- **The teardown's view models.** The frame that disposes of the conversation no longer clears its view models: 72 of
  that frame's 130 samples, 66 of them coroutines resuming inline as they are cancelled, 38 unwinding the exception.
  They are cleared in a main-thread message of their own after it (decision 5), outside Choreographer's `doFrame`. The
  message runs at once if no Compose frame is due (no recomposer has pending work). If one is, it runs again after
  that frame, and at most 1 s after the teardown even with an animation running all along, so within 4 s of Back.
  The conversation's tabs (forum topics, saved messages) clear theirs the same way.
  - Input that arrives while the message runs is queued, never lost. It is handled once the message ends, so it can
    wait for as long as the message runs. A frame is late only if it fell due while the message ran.
  - Not yet measured on the S24: the disposal frame alone, and how long the message takes. If the frame still misses
    its deadline, the next step splits the disposal across frames by subtree. If the message takes over 16 ms, the
    next step counts the conversation's live collectors at teardown.
- **Back's first two frames** (the owner's step 8b re-measure: frame 2 over 8.33 ms from vsync to the RenderThread's
  end in 9 of 10 runs, laying out the list again and drawing two full-screen layers for the first time). Four trace
  sections tell what the list catches up on there, and in which frame:
  - `closeChat.list.resume`: around the covered list's lifecycle going from CREATED to RESUMED, with its collectors
    starting inside it.
  - `chats.uiState.recompute`: an async section from the chat list state's upstream starting again to its first value.
    It shows only when the upstream had stopped, more than 5 s after the list stopped collecting it.
  - `closeChat.list.firstState`: a mark in the first frame that composes a list state other than the one held while
    the list was stopped.
  - `closeChat.navBar.show`: a mark in the frame whose composition shows the floating navigation bar again.
  - Measured on the S24 (main at `219fb9872`): the list's state lands in frame 1 and its upstream never restarted, so
    it stays as it is. Frame 2 still rendered both layers for the first time and measured the bar again.
  - So the first renders get a frame each, and the motion is not delayed. From Back by the button, the conversation's
    alpha stays under 1 by less than half a colour step: frame 1, which draws it anyway, draws it into its layer, and
    frame 2 renders only the list's. The bar coming back in frame 2 is placed again, not measured.

## Consequences

- Back from a chat opened from the list stops composing the Chats tab; the list keeps its exact scroll position and
  state because it never left.
- The Chats destination grows: one pane now has the two layers expanded windows have side by side, and the navigation
  bar follows a pane as well as the back stack.
- The list's data stops while covered and catches up from Back's first frame: an unread count changed meanwhile can
  update during the Back animation instead of before it.
- Opening a chat from somewhere other than the list is unchanged, so two ways of showing a conversation remain (pane
  and pushed), as they do on expanded windows today.
- If the measurement does not show the gain, the change is reverted (step 7), as the trimming was. Step 7 showed it in
  Back's first frames but missed the framestats targets, on slow frames that closing the conversation causes; the
  owner kept the change and added step 8 instead.
