-- Where the freeze at the start of each opening and closing of the media viewer goes, in a trace recorded with
-- tools/perfetto/media-viewer.sh (docs/PERFORMANCE.md §9, "Opening and closing media"; ADR 0052). Run each numbered
-- SELECT on its own, after the two views (and, for 6 to 8, the third): trace_processor_shell -q prints only the last
-- SELECT of a file. Or paste the views and one query at a time into the "Query (SQL)" page of https://ui.perfetto.dev.
-- "Window" = from the input that started it (the tap's or back's deliverInputEvent on the main thread) until 100 ms
-- after the first frame of its transform (overlayEnter / overlayExit), so a long first frame of the transform counts.

DROP VIEW IF EXISTS mv_slice;
CREATE VIEW mv_slice AS
SELECT slice.id, slice.ts, slice.dur, slice.name, slice.depth, thread.is_main_thread AS main, thread.name AS tname
FROM slice JOIN thread_track AS tt ON slice.track_id = tt.id JOIN thread USING (utid) JOIN process USING (upid)
WHERE process.name LIKE 'dev.kyralabs.pingogram%' AND (thread.is_main_thread OR thread.name = 'RenderThread');

DROP VIEW IF EXISTS mv_gap;
CREATE VIEW mv_gap AS
SELECT
  s.id AS gap_id,
  CASE s.name WHEN 'openMedia' THEN 'open' ELSE 'close' END AS kind,
  s.ts AS section_ts,
  COALESCE((SELECT MAX(i.ts) FROM mv_slice AS i
            WHERE i.main AND i.name LIKE 'deliverInputEvent%' AND i.ts <= s.ts AND i.ts > s.ts - 300000000), s.ts)
    AS input_ts,
  (SELECT MIN(t.ts) FROM slice AS t
   WHERE t.name = CASE s.name WHEN 'openMedia' THEN 'overlayEnter' ELSE 'overlayExit' END
     AND t.ts >= s.ts AND t.ts < s.ts + 2000000000) AS transform_ts
FROM slice AS s
WHERE s.name IN ('openMedia', 'closeMedia');

-- 1. Each opening and closing: input → section, input → first frame of the transform, frames drawn before it, and
--    the longest main-thread frame and RenderThread draw in the window.
SELECT
  kind,
  ROUND((section_ts - input_ts) / 1e6, 1) AS input_to_section_ms,
  ROUND((transform_ts - input_ts) / 1e6, 1) AS input_to_transform_ms,
  (SELECT COUNT(*) FROM mv_slice AS f WHERE f.main AND f.depth = 0 AND f.name LIKE 'Choreographer#doFrame%'
     AND f.ts >= input_ts AND f.ts < transform_ts) AS frames_before_transform,
  (SELECT ROUND(MAX(f.dur) / 1e6, 1) FROM mv_slice AS f WHERE f.main AND f.depth = 0
     AND f.name LIKE 'Choreographer#doFrame%' AND f.ts >= input_ts AND f.ts < transform_ts + 100000000) AS longest_main_ms,
  (SELECT ROUND(MAX(d.dur) / 1e6, 1) FROM mv_slice AS d WHERE NOT d.main AND d.depth = 0
     AND d.name GLOB 'DrawFrame*' AND d.ts >= input_ts AND d.ts < transform_ts + 100000000) AS longest_render_ms
FROM mv_gap
ORDER BY section_ts;

-- 2. The shape of the freeze: the window's frames in order (0 = the first after the input), median and worst
--    main-thread frame and RenderThread draw across all openings (then closings), and how many of them start before
--    the transform's first frame.
SELECT
  kind,
  idx AS frame,
  COUNT(*) AS samples,
  ROUND(AVG(main_dur) / 1e6, 1) AS main_avg_ms,
  ROUND(MAX(main_dur) / 1e6, 1) AS main_max_ms,
  ROUND(AVG(render_dur) / 1e6, 1) AS render_avg_ms,
  ROUND(MAX(render_dur) / 1e6, 1) AS render_max_ms,
  SUM(before_transform) AS before_transform
FROM (
  SELECT
    g.kind,
    ROW_NUMBER() OVER (PARTITION BY g.gap_id ORDER BY f.ts) - 1 AS idx,
    f.dur AS main_dur,
    (SELECT MAX(d.dur) FROM mv_slice AS d WHERE NOT d.main AND d.depth = 0 AND d.name GLOB 'DrawFrame*'
       AND d.ts >= f.ts AND d.ts < f.ts + f.dur + 8000000) AS render_dur,
    CASE WHEN f.ts < g.transform_ts THEN 1 ELSE 0 END AS before_transform
  FROM mv_gap AS g
  JOIN mv_slice AS f ON f.main AND f.depth = 0 AND f.name LIKE 'Choreographer#doFrame%'
    AND f.ts >= g.input_ts AND f.ts < g.transform_ts + 100000000
)
GROUP BY kind, idx
ORDER BY kind, idx;

-- 3. What the main thread did in the windows (Compose's recompose/measure/layout/draw, view model and Hilt work,
--    binder calls, relayoutWindow, semantics), summed over all windows of each kind, deepest useful levels included.
SELECT
  g.kind,
  f.name AS slice,
  COUNT(*) AS times,
  ROUND(SUM(f.dur) / 1e6, 1) AS total_ms,
  ROUND(MAX(f.dur) / 1e6, 1) AS max_ms
FROM mv_gap AS g
JOIN mv_slice AS f ON f.main AND f.depth BETWEEN 1 AND 8 AND f.ts >= g.input_ts AND f.ts < g.transform_ts + 100000000
WHERE f.name NOT LIKE 'Choreographer#doFrame%'
GROUP BY g.kind, f.name
HAVING total_ms >= 2
ORDER BY g.kind, total_ms DESC
LIMIT 80;

-- 4. What the RenderThread did in the windows (syncFrameState, recording a large layer again, uploading bitmaps,
--    waiting for the GPU).
SELECT
  g.kind,
  d.name AS slice,
  COUNT(*) AS times,
  ROUND(SUM(d.dur) / 1e6, 1) AS total_ms,
  ROUND(MAX(d.dur) / 1e6, 1) AS max_ms
FROM mv_gap AS g
JOIN mv_slice AS d ON NOT d.main AND d.depth BETWEEN 0 AND 4 AND d.ts >= g.input_ts
  AND d.ts < g.transform_ts + 100000000
GROUP BY g.kind, d.name
HAVING total_ms >= 1
ORDER BY g.kind, total_ms DESC
LIMIT 40;

-- 5. CPU per thread of the app in the windows (main, RenderThread, Coil and DefaultDispatcher decodes, TDLib, GC's
--    HeapTaskDaemon), and the main thread's state (R = waiting for a core, D = IO or a lock, S = sleeping/binder).
SELECT
  g.kind,
  thread.name AS thread,
  ROUND(SUM(MIN(sched.ts + sched.dur, g.transform_ts + 100000000) - MAX(sched.ts, g.input_ts)) / 1e6, 1) AS cpu_ms
FROM mv_gap AS g
JOIN sched ON sched.ts < g.transform_ts + 100000000 AND sched.ts + sched.dur > g.input_ts
JOIN thread USING (utid)
JOIN process USING (upid)
WHERE process.name LIKE 'dev.kyralabs.pingogram%'
GROUP BY g.kind, thread.name
HAVING cpu_ms >= 2
ORDER BY g.kind, cpu_ms DESC
LIMIT 40;

SELECT
  g.kind,
  ts.state,
  ROUND(SUM(MIN(ts.ts + ts.dur, g.transform_ts + 100000000) - MAX(ts.ts, g.input_ts)) / 1e6, 1) AS ms
FROM mv_gap AS g
JOIN thread_state AS ts ON ts.ts < g.transform_ts + 100000000 AND ts.ts + ts.dur > g.input_ts
JOIN thread USING (utid)
JOIN process USING (upid)
WHERE process.name LIKE 'dev.kyralabs.pingogram%' AND thread.is_main_thread
GROUP BY g.kind, ts.state
ORDER BY g.kind, ms DESC;

-- 6. The transform's own first frames, aligned on its start rather than on the input: frame 0 is the first main-thread
--    frame that starts at or after the transform's first (overlayEnter / overlayExit began in frame -1, which set its
--    target), so the same row compares the same moment of the transform across builds. Per opening and closing: the
--    main thread's doFrame, the RenderThread's longest draw from that frame's start until 8 ms after it ended (as in
--    2), and the frame timeline's verdict for it (matched by its vsync id; empty before Android 12).
DROP VIEW IF EXISTS mv_transform_frame;
CREATE VIEW mv_transform_frame AS
SELECT
  g.gap_id,
  g.kind,
  ROW_NUMBER() OVER (PARTITION BY g.gap_id ORDER BY f.ts) - 2 AS idx,
  f.ts,
  SUBSTR(f.name, 23) AS vsync,
  f.dur AS main_dur,
  (SELECT MAX(d.dur) FROM mv_slice AS d WHERE NOT d.main AND d.depth = 0 AND d.name GLOB 'DrawFrame*'
     AND d.ts >= f.ts AND d.ts < f.ts + f.dur + 8000000) AS render_dur,
  (SELECT MAX(a.dur) FROM actual_frame_timeline_slice AS a JOIN process AS p USING (upid)
   WHERE p.name LIKE 'dev.kyralabs.pingogram%' AND a.name = SUBSTR(f.name, 23)) AS frame_dur,
  (SELECT GROUP_CONCAT(DISTINCT a.jank_type) FROM actual_frame_timeline_slice AS a JOIN process AS p USING (upid)
   WHERE p.name LIKE 'dev.kyralabs.pingogram%' AND a.name = SUBSTR(f.name, 23)) AS jank_type
FROM mv_gap AS g
JOIN mv_slice AS f ON f.main AND f.depth = 0 AND f.name LIKE 'Choreographer#doFrame %'
  AND f.ts < g.transform_ts + 2000000000
  AND f.ts >= (SELECT MAX(p.ts) FROM mv_slice AS p WHERE p.main AND p.depth = 0
               AND p.name LIKE 'Choreographer#doFrame %' AND p.ts <= g.transform_ts)
WHERE g.transform_ts IS NOT NULL;

SELECT
  kind,
  DENSE_RANK() OVER (PARTITION BY kind ORDER BY gap_id) AS n,
  idx AS frame,
  ROUND(main_dur / 1e6, 1) AS main_ms,
  ROUND(render_dur / 1e6, 1) AS render_ms,
  ROUND(frame_dur / 1e6, 1) AS frame_ms,
  jank_type
FROM mv_transform_frame
WHERE idx BETWEEN -1 AND 4
ORDER BY kind, gap_id, idx;

-- 6b. The same frames across all openings (then closings): average and worst on both threads, and how many the frame
--     timeline called late with which kinds of jank.
SELECT
  kind,
  idx AS frame,
  COUNT(*) AS samples,
  ROUND(AVG(main_dur) / 1e6, 1) AS main_avg_ms,
  ROUND(MAX(main_dur) / 1e6, 1) AS main_max_ms,
  ROUND(AVG(render_dur) / 1e6, 1) AS render_avg_ms,
  ROUND(MAX(render_dur) / 1e6, 1) AS render_max_ms,
  SUM(CASE WHEN jank_type IS NOT NULL AND jank_type != 'None' THEN 1 ELSE 0 END) AS late,
  GROUP_CONCAT(DISTINCT CASE WHEN jank_type != 'None' THEN jank_type END) AS jank_types
FROM mv_transform_frame
WHERE idx BETWEEN -1 AND 4
GROUP BY kind, idx
ORDER BY kind, idx;

-- 7. The longest main-thread frame of each whole transform (overlayEnter / overlayExit, its first section after the
--    input): how long the section ran, which frame of it (counted as in 6) was the longest, and that frame's
--    RenderThread draw and jank.
SELECT
  kind,
  n,
  section_ms,
  frame,
  main_ms,
  render_ms,
  jank_type
FROM (
  SELECT
    t.kind,
    DENSE_RANK() OVER (PARTITION BY t.kind ORDER BY t.gap_id) AS n,
    ROUND(s.dur / 1e6, 1) AS section_ms,
    t.idx AS frame,
    ROUND(t.main_dur / 1e6, 1) AS main_ms,
    ROUND(t.render_dur / 1e6, 1) AS render_ms,
    t.jank_type,
    ROW_NUMBER() OVER (PARTITION BY t.gap_id ORDER BY t.main_dur DESC) AS rank
  FROM mv_transform_frame AS t
  JOIN mv_gap AS g USING (gap_id)
  JOIN slice AS s ON s.ts = g.transform_ts
    AND s.name = CASE g.kind WHEN 'open' THEN 'overlayEnter' ELSE 'overlayExit' END
  WHERE t.idx >= 0 AND t.ts < s.ts + s.dur
)
WHERE rank = 1
ORDER BY kind, n;

-- 8. What the RenderThread did drawing the transform's frames -1 to 1 (as numbered in 6), summed over all openings
--    (then closings): bitmap uploads, recording layers, shader compiles and waiting for the GPU. Each draw is matched
--    to its frame by the vsync id its DrawFrames slice names (Android 12 and later; empty before).
SELECT
  t.kind,
  t.idx AS frame,
  d.name AS slice,
  COUNT(*) AS times,
  ROUND(SUM(d.dur) / 1e6, 1) AS total_ms,
  ROUND(MAX(d.dur) / 1e6, 1) AS max_ms
FROM mv_transform_frame AS t
JOIN mv_slice AS r ON NOT r.main AND r.depth = 0 AND r.name = 'DrawFrames ' || t.vsync
JOIN mv_slice AS d ON NOT d.main AND d.depth BETWEEN 1 AND 6 AND d.ts >= r.ts AND d.ts < r.ts + r.dur
WHERE t.idx BETWEEN -1 AND 1
GROUP BY t.kind, t.idx, d.name
HAVING total_ms >= 1
ORDER BY t.kind, t.idx, total_ms DESC
LIMIT 90;
