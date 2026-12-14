# 0051. Scroll frame CPU P90 is reported, not budgeted

- Status: accepted (owner, 2026-12-13)
- Concerns the scroll budgets of `docs/PERFORMANCE.md` §1 ("P90 frame ≤ 8 ms", "P90 ≤ 10 ms"),
  `benchmark/budgets.json` (`ChatListScrollBenchmark.*`, `ConversationScrollBenchmark.*`,
  `frameDurationCpuMs.P90`) and the regression check of `tools/benchmark/compare.py`.

## Context

`frameDurationCpuMs` is the time a frame spends on the CPU, from the main thread's `Choreographer#doFrame` to the end
of the RenderThread's `DrawFrame`. That end includes the RenderThread's wait for a display buffer: when the app
produces frames ahead of the display, the buffer queue is full and the RenderThread blocks until SurfaceFlinger
releases one (Buffer Stuffing in the frame timeline, `docs/adr/0042-stutter-instead-of-late-frames.md`). The wait is
the display's pace, not the app's work, and no change in the app shortens it except producing frames more slowly.

On the owner's Galaxy S24 Ultra at 120 Hz (traces of 2026-12-12, A/B/A, after the chat list stopped recomposing at
rest), the app ran ahead of the display on 94–97% of the chat list's scroll frames. Stutter fell to 0.03% with the
profile and 0.22% without (budget 0.5%), frame CPU P99 fell by 27–35%, and no figure regressed by more than 10%; the
P90 stayed at 8.7 ms against its 8 ms budget. A P90 at 120 Hz (8.3 ms a frame) sits where the buffer wait lands on
nearly every frame, so it moves with the display's queue as much as with the app's work, as late frames did before
ADR 0042.

## Decision

1. **Frame CPU P90 of the scroll benchmarks is reported, not a gate.** For every `*ScrollBenchmark` (the chat list,
   the conversation, Bookmarks), in both compilation modes, `frameDurationCpuMs.P90` fails neither a budget nor the
   10% regression check. `compare.py` prints it with each scroll benchmark's frame line and in the comparison with the
   baseline, for the record (§9).
2. **The user-felt measures stay gates.** Stutter (at most 0.5% of frames more than 16 ms late, ADR 0042) for both
   lists, and frames over 32 ms of CPU for the chat list (0 with the profile, at most 5 without), as §1 sets them.
3. **The other frame figures keep the regression check.** P50, P95 and P99 of `frameDurationCpuMs` still fail a run
   that is more than 10% above the baseline: the buffer wait is roughly the same from run to run, so a 10% rise in
   them is work the app added (in the 2026-12-12 run, P95 fell 9–17%).
4. **How it is applied.** `benchmark/budgets.json` drops `frameDurationCpuMs.P90` from the four scroll keys;
   `compare.py` leaves it out of the regression failures of scroll benchmarks and marks it as reported.

## Consequences

- A scroll is judged by what a user sees: frames that arrive late enough to show as a hitch, and frames long enough
  to drop. A display that the app outruns no longer fails a release.
- A slow creep in a scroll frame's typical cost shows in P95 and P99 before it reaches stutter; P90 is still in the
  output, and §9's history keeps recording it.
- Benchmarks outside the scroll ones (opening a chat, catching up, opening media) keep their P90 in the regression
  check: their frames are few and mostly bound by their own work.
- Alternatives not taken: raising the P90 budgets to the measured value (they would still move with the display's
  queue, and the chat list's 8.7 ms would only buy room until the next phone); subtracting the RenderThread's
  `dequeueBuffer` wait from each frame (needs trace processing in `compare.py` for each run, which `FrameTimingMetric`
  does not give).
