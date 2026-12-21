# 0055. The idle chat list's memory budget

- Status: proposed (2026-12-21), for the owner to decide
- Concerns the "Memory, chat list idle" budget of `docs/PERFORMANCE.md` §1 (≤ 120 MB PSS), `benchmark/budgets.json` and
  `ChatListIdleMemoryBenchmark`. This proposal changes none of them; a follow-up does once an option is accepted.

## Context

The 120 MB were set before the first PSS reading, and no reading has met them. On the owner's Galaxy S24 Ultra at
1440×3120, 10 s after the chat list is drawn (MB of 1000 kB, as `dumpsys meminfo` prints them):

| PSS | v2.7.0 release run, median | v2.8.0 baseline, median | By hand, 2026-12-20 |
|---|---|---|---|
| Total | 261 | 230.4 | 220.9 |
| Graphics | 95 | 100.2 | 93.6 |
| of which `EGL mtrack` | not recorded | not recorded | 73.2 |
| Total without `EGL mtrack` | about 188 | about 157 | 147.7 |

"About" takes the 73.2 MB from 2026-12-20 for the other two runs. That reading's breakdown
(`docs/audit/chat-list-idle-memory-2026-12.md` §5) shows what the total is made of:

- **The window's four buffers: 72 MB.** The system sets their size and number for the screen, and any app drawn there
  pays the same. They are all of `EGL mtrack` but the avatars' hardware bitmaps (about 1 MB). Home frees them.
- **What the app and its libraries hold: about 149 MB**, among it 27 MB of TDLib, 13 MB of the renderer, 32 MB of code
  and 20 MB of Java heap. So 120 MB is out of reach at this resolution even with the buffers left out.

Nothing checks the 120 MB today: `budgets.json` has no entry for it, so `compare.py` only fails a run more than 10%
above the baseline.

## Options

### A. A budget without the window's buffers: ≤ 170 MB (recommended)

- **Number.** 147.7 MB measured, plus 15%. v2.8.0's run passes (about 157), v2.7.0's fails (about 188).
- **Check.** `MeminfoMetric` also reads the `EGL mtrack` row, which the same `dumpsys meminfo` prints in the table above
  the App Summary, and reports the total less that row as `meminfoPssWithoutEglKb`. `budgets.json` gets
  `ChatListIdleMemoryBenchmark.idle` with `meminfoPssWithoutEglKb.median` at 170000. `compare.py` needs no change: it
  checks any key of `budgets.json`, and compares any figure ending in `Kb` with the baseline.
- **For.** One number for every resolution and any number of buffers, and all of it is memory the app can change.
- **Against.** Hardware bitmaps leave the budget with the buffers. The Graphics row keeps its 10% check, so a cache of
  them that grows by about 10 MB still fails the run. The renderer's GPU memory (18 MB) stays in, and part of it grows
  with the screen.

### B. A total per resolution: ≤ 245 MB at 1440×3120, ≤ 215 MB at 1080×2340

- **Number.** 1440×3120: 220.9 and 230.4 MB measured; 245 is option A's 170 plus the 73 MB of `EGL mtrack`. 1080×2340:
  not measured, only computed. Four buffers there take 39.5 MB instead of 71.8, so the limit is about 32 MB lower.
- **Check.** The benchmark reads `wm size` and names its figure after it (`meminfoTotalPss1440x3120Kb`), with one limit
  each in `budgets.json`. `compare.py` must change: today it counts a limit whose figure is missing as a miss, so the
  resolution that was not run would always fail.
- **For.** It is the total Android shows for the app, and it includes the hardware bitmaps.
- **Against.** Each resolution needs its own reading, and the owner's phone stays at 1440×3120. A third of the number is
  the system's, so it changes with a phone that uses three buffers, without any change in the app.

### C. No fixed budget, only the 10% check: ≤ 253 MB for the next run

- **Number.** The v2.8.0 baseline's 230.4 MB plus 10%.
- **Check.** As today, with nothing to build: `compare.py` compares `meminfoTotalPssKb.median` with the baseline. §1's
  row would say that the figure is compared, not budgeted.
- **For.** No number to defend, and it works on any device with a baseline.
- **Against.** The baseline is recorded again at each release, so memory can grow by up to 10% a release without anyone
  deciding it. As 73 MB of the total never move, those 10% are about 15% of what the app holds.

## Recommendation

Option A. It is the only one that holds the app to memory it controls, and it keeps one number for all phones. The 10%
check against the baseline stays beside it, for the total and for each row.

## Questions for the owner

1. Which option, and is 170 MB the right limit for A? It rests on one reading by hand; the first benchmark run with the
   new figure would confirm it.
2. How many accounts were signed in for these readings? §1's memory budgets are for one account, and the audit only says
   "the owner's accounts". With more than one, the limit is looser than it looks.

## Consequences, once accepted

- A follow-up PR changes §1's row, `budgets.json`, `MeminfoMetric` (options A and B), `compare.py` (option B) and the
  reading by hand in `docs/RELEASE.md`.
- With A or B, the new figure joins `benchmark/baselines/galaxy-s24-ultra.json` with the next recorded run. Until then,
  `compare.py` run on that baseline file reports it as not measured.
- §1's 250 MB for a chat with 10,000 messages also counts the window's buffers. It is not part of this decision.
- Not offered: reaching 120 MB by cutting TDLib's caches or the accounts started at once. Both are product decisions,
  and TDLib's 27 MB would not be enough.
