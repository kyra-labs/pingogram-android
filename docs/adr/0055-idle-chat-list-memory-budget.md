# 0055. The idle chat list's memory budget

- Status: accepted, 2026-12-22 (owner decision): option A, the total without graphics, at 165 MB. Proposed 2026-12-21;
  option A reworked 2026-12-22 after five runs on the phone
- Concerns the "Memory, chat list idle" budget of `docs/PERFORMANCE.md` §1 (≤ 120 MB PSS), `benchmark/budgets.json` and
  `ChatListIdleMemoryBenchmark`. This record changes none of them; a follow-up PR does.

## Context

The 120 MB were set before the first PSS reading, and no reading has met them. On the owner's Galaxy S24 Ultra at
1440×3120 with one account signed in, 10 s after the chat list is drawn (MB of 1000 kB, as `dumpsys meminfo` prints
them; the benchmark's medians, with the lowest and highest of its five runs):

| PSS | v2.7.0 | v2.8.0 (the baseline) | By hand, 2026-12-20 | `main` at `f5467bd60`, 2026-12-22 |
|---|---|---|---|---|
| Total | 261 | 230.4 (224.7–258.4) | 220.9 | 259.9 (227.4–276.8) |
| Graphics | 95 | 100.2 (91.6–130.3) | 93.6 | 124.7 (93.1–133.1) |
| of which `EGL mtrack` | not recorded | not recorded | 73.2 | 73.1 (73.0–73.5) |
| of which `GL mtrack` | not recorded | not recorded | 18.3 | 49.7 (17.4–58.3) |
| Total without `EGL mtrack` | about 188 | about 157 (152–185) | 147.7 | 186.9 (154.3–203.8) |
| Total without graphics | about 166 | 128.8 (125.3–135.6) | 127.3 | 142.7 (133.8–151.9) |

"About" takes 73 MB of `EGL mtrack` for the runs that did not record it, or one median less another. What the figures
show:

- **`EGL mtrack` is the window's four buffers, 72 MB, and it is steady.** The system sets their size and number for the
  screen, and any app drawn there pays the same. The rest of it is the avatars' hardware bitmaps (about 1 MB,
  `docs/audit/chat-list-idle-memory-2026-12.md` §5).
- **`GL mtrack`, the GPU driver's memory for the app, has two states.** On 2026-12-22 it was 17 or 18 MB in two runs and
  50 to 58 MB in three: 31 to 41 MB more. v2.8.0's graphics had the same two states: 92 to 100 MB in three runs, 130 MB
  in two. Most of it is the chat list's crossfade from loading to the chats at a start: a start trace of 2026-12-21
  (`main` at `b2c46cdf3`) shows an offscreen layer of 1440×2322 for each of its two sides, about 14 MB each, and 32 to
  37 MB of the renderer's memory purgeable, but still held, after it.
- **So the median of any figure with `GL mtrack` in it depends on how many of the five runs are in the higher state**:
  two in v2.8.0, three now. That is part of the total's 13% and of graphics' 24% over the baseline.
- **Without graphics the app is steady, and 11% above v2.8.0** (128.8 to 142.7 MB). Code grew from 38.0 to 43.4 MB and is
  the same in every run (43.3–43.6). The Java heap's median grew from 21.9 to 28.4 MB, but it swings from 21.2 to
  36.4 MB between runs. The native heap did not grow.

Nothing checks the 120 MB today: `budgets.json` has no entry for it, so `compare.py` only fails a run more than 10%
above the baseline.

## Options

### A. A budget without graphics: ≤ 165 MB (accepted)

- **Number.** The median of the five runs of 2026-12-22, 142.7 MB, plus the usual 15%. All five runs are under it;
  v2.7.0's run (about 166) is just over.
- **What it takes as given.** 165 MB accepts the 11% growth since v2.8.0 (128.8 to 142.7 MB) before anyone has explained
  it, and leaves room for 22 MB more. The budget will not catch either: the 10% check against the baseline has to. It
  does so for this run, by the total (+13%), the Java heap (+30%) and code (+14%).
- **The stricter proposal, not taken: 150 MB**, the same median plus 5%. Four of the five runs are under it, and the
  7 MB left are about twice what a median of five moves by chance (the runs' standard deviation is 7.4 MB). v2.8.0's
  128.8 MB plus 15% comes to the same (148), so it would have held the app to v2.8.0's size.
- **Check.** `MeminfoMetric` already reads the total and the Graphics row, and will report the one less the other as
  `meminfoPssWithoutGraphicsKb`. `budgets.json` gets `ChatListIdleMemoryBenchmark.idle` with
  `meminfoPssWithoutGraphicsKb.median` at 165000. `compare.py` needs no change: it checks any key of `budgets.json`, and
  compares any figure ending in `Kb` with the baseline.
- **For.** The steadiest figure: 125 to 152 MB over the ten runs of v2.8.0 and 2026-12-22, where the total goes from 225
  to 277. One number for every resolution and any number of buffers.
- **Against.** The renderer's GPU memory and the hardware bitmaps leave the budget. Only the 10% check on the Graphics
  row still sees them, and with the two states that check passes or fails by chance: graphics has to be read run by run
  until the crossfade no longer leaves its layers behind.

**Its first form**, the total without `EGL mtrack` only, at 170 MB, was the owner's choice on 2026-12-22 with the limit
left open until these runs. It took the window's buffers for the part that moves. They do not move, and four of the five
runs are over 170 MB. A limit with 15% above that run's median would be 215 MB, which leaves the app room to grow by
about 60 MB unseen in a run of the lower state.

### B. A total per resolution: ≤ 300 MB at 1440×3120

- **Number.** 259.9 MB measured, plus 15%. The 245 MB this ADR first proposed fail that run. 1080×2340 is not measured:
  its four buffers take 32 MB less, and what the extra GPU memory takes there is unknown.
- **Check.** The benchmark reads `wm size` and names its figure after it (`meminfoTotalPss1440x3120Kb`), with one limit
  each in `budgets.json`. `compare.py` must change: today it counts a limit whose figure is missing as a miss, so the
  resolution that was not run would always fail.
- **For.** It is the total Android shows for the app, with all of its graphics.
- **Against.** Each resolution needs its own reading. A quarter of the number is the system's, and the two states of
  `GL mtrack` need so wide a limit that a run of the lower state could grow by 70 MB unseen.

### C. No fixed budget, only the 10% check: ≤ 253 MB for the next run

- **Number.** The v2.8.0 baseline's 230.4 MB plus 10%. The run of 2026-12-22 fails it.
- **Check.** As today, with nothing to build: `compare.py` compares `meminfoTotalPssKb.median` with the baseline. §1's
  row would say that the figure is compared, not budgeted.
- **For.** No number to defend, and it works on any device with a baseline.
- **Against.** The baseline is recorded again at each release, so memory can grow by up to 10% a release without anyone
  deciding it, and the two states alone can move the median by more than that.

## Decision

Option A, without all of graphics, at 165 MB (owner, 2026-12-22). It holds the app to memory it controls with a figure
that repeats, and it keeps one number for all phones. The 10% check against the baseline stays beside it, for the total
and for each row, and is what catches growth below the limit.

Two findings of these runs are followed up apart from this decision, before the next release: the crossfade's 31 to
41 MB of `GL mtrack`, and the 11% since v2.8.0.

## Consequences

- A follow-up PR changes §1's row, `budgets.json`, `MeminfoMetric` and the reading by hand in `docs/RELEASE.md`. The
  benchmark then also reports `EGL mtrack` and `GL mtrack` as figures of their own, so the two states show in each run.
- The new figure joins `benchmark/baselines/galaxy-s24-ultra.json` with the next recorded run. Until then the 10% check
  covers it only through the total and its rows, and `compare.py` run on that baseline file itself reports the figure as
  not measured.
- §1's 250 MB for a chat with 10,000 messages also counts graphics. It is not part of this decision.
- Not offered: reaching 120 MB by cutting TDLib's caches or the accounts started at once. Both are product decisions,
  and TDLib's 27 MB would not be enough.
