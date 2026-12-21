-- Where the freeze at the start of each opening and closing of the media viewer goes, in a trace recorded with
-- tools/perfetto/media-viewer.sh (docs/PERFORMANCE.md §9, "Opening and closing media"; ADR 0052). To run it all:
--   python3 tools/perfetto/summarize.py TRACE tools/perfetto/media-viewer-gaps.sql > gaps.txt
-- which runs one statement at a time. Each numbered query also runs alone after the setup (everything above query 1:
-- two views and six tables): trace_processor_shell -q fails when more than one statement returns rows, so give it
-- the setup and one numbered query per file. In https://ui.perfetto.dev's "Query (SQL)" page, run the setup once.
-- "Window" = from the input that started it (the tap's or back's deliverInputEvent on the main thread) until 100 ms
-- after the first frame of its transform (overlayEnter / overlayExit), so a long first frame of the transform counts.

DROP VIEW IF EXISTS mv_slice;
CREATE VIEW mv_slice AS
SELECT slice.id, slice.ts, slice.dur, slice.name, slice.depth, slice.track_id, thread.is_main_thread AS main,
  thread.name AS tname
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

-- The frames of each transform, materialised once (a view of them was recomputed for every row it was joined with):
-- the app's main-thread frames and RenderThread draws with the vsync id each names (the "Choreographer#doFrame 123"
-- and "DrawFrames 123" slices; the draws' id is empty before Android 12), the frame timeline's verdict per vsync id
-- (empty before Android 12), and each transform's section.
DROP TABLE IF EXISTS mv_main_frames;
CREATE TABLE mv_main_frames AS
SELECT s.id, s.ts, s.dur, SUBSTR(s.name, 23) AS vsync
FROM slice AS s JOIN thread_track AS tt ON s.track_id = tt.id JOIN thread USING (utid) JOIN process USING (upid)
WHERE process.name LIKE 'dev.kyralabs.pingogram%' AND thread.is_main_thread AND s.depth = 0
  AND s.name LIKE 'Choreographer#doFrame %';

DROP TABLE IF EXISTS mv_draws;
CREATE TABLE mv_draws AS
SELECT s.id, s.ts, s.dur, s.track_id, CASE WHEN INSTR(s.name, ' ') > 0 THEN SUBSTR(s.name, INSTR(s.name, ' ') + 1) END
  AS vsync
FROM slice AS s JOIN thread_track AS tt ON s.track_id = tt.id JOIN thread USING (utid) JOIN process USING (upid)
WHERE process.name LIKE 'dev.kyralabs.pingogram%' AND thread.name = 'RenderThread' AND s.depth = 0
  AND s.name GLOB 'DrawFrame*';

DROP TABLE IF EXISTS mv_frame_verdicts;
CREATE TABLE mv_frame_verdicts AS
SELECT a.name AS vsync, MAX(a.dur) AS dur, GROUP_CONCAT(DISTINCT a.jank_type) AS jank_type
FROM actual_frame_timeline_slice AS a JOIN process USING (upid)
WHERE process.name LIKE 'dev.kyralabs.pingogram%'
GROUP BY a.name;

-- Each transform once: its gap, its section's start and end, and the start of frame -1 (the main-thread frame it
-- began in, which set its target).
DROP TABLE IF EXISTS mv_transforms;
CREATE TABLE mv_transforms AS
SELECT
  g.gap_id,
  g.kind,
  g.transform_ts,
  s.ts + s.dur AS section_end,
  (SELECT MAX(f.ts) FROM mv_main_frames AS f WHERE f.ts <= g.transform_ts) AS first_frame_ts
FROM mv_gap AS g
JOIN slice AS s ON s.ts = g.transform_ts
  AND s.name = CASE g.kind WHEN 'open' THEN 'overlayEnter' ELSE 'overlayExit' END;

-- Frame 0 is the first main-thread frame that starts at or after the transform's first, frame -1 the one it began in,
-- so the same index is the same moment of the transform in every build; frames up to 2 s after it. Each frame's
-- RenderThread draw and frame timeline verdict are the ones with its vsync id (Android 12 and later; empty before).
DROP TABLE IF EXISTS mv_transform_frames;
CREATE TABLE mv_transform_frames AS
SELECT
  t.gap_id,
  t.kind,
  t.section_end,
  ROW_NUMBER() OVER (PARTITION BY t.gap_id ORDER BY f.ts) - 2 AS idx,
  f.ts,
  f.vsync,
  f.dur AS main_dur,
  d.dur AS render_dur,
  v.dur AS frame_dur,
  v.jank_type
FROM mv_transforms AS t
JOIN mv_main_frames AS f ON f.ts >= t.first_frame_ts AND f.ts < t.transform_ts + 2000000000
LEFT JOIN (SELECT vsync, MAX(dur) AS dur FROM mv_draws GROUP BY vsync) AS d ON d.vsync = f.vsync
LEFT JOIN mv_frame_verdicts AS v ON v.vsync = f.vsync;

-- The frames the RenderThread draws on its own during each transform: not sent by a main-thread frame but started by
-- its own frame callback (a ripple, an animation it runs itself), so no main-thread frame has their vsync id. HWUI
-- names them "prepareAndDraw", with the vsync id since Android 12, under "dispatchFrameCallbacks". Each is counted
-- with the transform's frame it was drawn after (idx), from frame -1 to the end of the transform's section.
DROP TABLE IF EXISTS mv_own_draws;
CREATE TABLE mv_own_draws AS
SELECT
  t.gap_id,
  t.kind,
  t.transform_ts,
  s.id,
  s.ts,
  s.dur,
  s.track_id,
  s.depth,
  (SELECT MAX(f.idx) FROM mv_transform_frames AS f WHERE f.gap_id = t.gap_id AND f.ts <= s.ts) AS idx
FROM mv_transforms AS t
JOIN mv_slice AS s ON NOT s.main AND s.name GLOB 'prepareAndDraw*' AND s.ts >= t.first_frame_ts
  AND s.ts < t.section_end;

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
--    HeapTaskDaemon).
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
-- 5b. The main thread's state in the windows (R = waiting for a core, D = IO or a lock, S = sleeping or in a binder
--     call).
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


-- 6. The transform's own first frames, aligned on its start rather than on the input (mv_transform_frames above), so
--    builds whose transforms start after a different number of frames compare the same moment. Per opening and
--    closing, frames -1 to 4: the main thread's doFrame, the RenderThread's draw of the same vsync, and the frame
--    timeline's verdict.
SELECT
  kind,
  DENSE_RANK() OVER (PARTITION BY kind ORDER BY gap_id) AS n,
  idx AS frame,
  ROUND(main_dur / 1e6, 1) AS main_ms,
  ROUND(render_dur / 1e6, 1) AS render_ms,
  ROUND(frame_dur / 1e6, 1) AS frame_ms,
  jank_type
FROM mv_transform_frames
WHERE idx BETWEEN -1 AND 4
ORDER BY kind, gap_id, idx;

-- 6b. The same frames across all openings (then closings): average and worst on both threads and of the whole frame,
--     and how many the frame timeline called late with which kinds of jank.
SELECT
  kind,
  idx AS frame,
  COUNT(*) AS samples,
  ROUND(AVG(main_dur) / 1e6, 1) AS main_avg_ms,
  ROUND(MAX(main_dur) / 1e6, 1) AS main_max_ms,
  ROUND(AVG(render_dur) / 1e6, 1) AS render_avg_ms,
  ROUND(MAX(render_dur) / 1e6, 1) AS render_max_ms,
  ROUND(AVG(frame_dur) / 1e6, 1) AS frame_avg_ms,
  ROUND(MAX(frame_dur) / 1e6, 1) AS frame_max_ms,
  SUM(CASE WHEN jank_type IS NOT NULL AND jank_type != 'None' THEN 1 ELSE 0 END) AS late,
  GROUP_CONCAT(DISTINCT CASE WHEN jank_type != 'None' THEN jank_type END) AS jank_types
FROM mv_transform_frames
WHERE idx BETWEEN -1 AND 4
GROUP BY kind, idx
ORDER BY kind, idx;

-- 7. The longest main-thread frame of each whole transform (overlayEnter / overlayExit): which frame of it (numbered as
--    in 6) was the longest, and that frame's RenderThread draw and jank.
SELECT kind, n, frame, main_ms, render_ms, jank_type
FROM (
  SELECT
    kind,
    DENSE_RANK() OVER (PARTITION BY kind ORDER BY gap_id) AS n,
    idx AS frame,
    ROUND(main_dur / 1e6, 1) AS main_ms,
    ROUND(render_dur / 1e6, 1) AS render_ms,
    jank_type,
    ROW_NUMBER() OVER (PARTITION BY gap_id ORDER BY main_dur DESC) AS rank
  FROM mv_transform_frames
  WHERE idx >= 0 AND ts < section_end
)
WHERE rank = 1
ORDER BY kind, n;

-- 8. What the RenderThread did drawing the transform's frames -1 to 1, summed over all openings (then closings):
--    bitmap uploads, recording layers, shader compiles and waiting for the GPU. "the main thread's" are the draws of
--    those frames, matched by vsync id (Android 12 and later; empty before); "its own" are the frames the RenderThread
--    drew by itself after each of them (mv_own_draws above; any Android version). Only the slices inside those draws
--    are read.
SELECT
  kind,
  frame,
  draw,
  slice,
  COUNT(*) AS times,
  ROUND(SUM(dur) / 1e6, 1) AS total_ms,
  ROUND(MAX(dur) / 1e6, 1) AS max_ms
FROM (
  SELECT t.kind, t.idx AS frame, 'the main thread''s' AS draw, d.name AS slice, d.dur
  FROM mv_transform_frames AS t
  JOIN mv_draws AS r ON r.vsync = t.vsync
  JOIN slice AS d ON d.track_id = r.track_id AND d.ts >= r.ts AND d.ts < r.ts + r.dur AND d.depth BETWEEN 1 AND 6
  WHERE t.idx BETWEEN -1 AND 1
  UNION ALL
  SELECT o.kind, o.idx AS frame, 'its own' AS draw, d.name AS slice, d.dur
  FROM mv_own_draws AS o
  JOIN slice AS d ON d.track_id = o.track_id AND d.ts >= o.ts AND d.ts < o.ts + o.dur
    AND d.depth BETWEEN o.depth + 1 AND o.depth + 6
  WHERE o.idx BETWEEN -1 AND 1
)
GROUP BY kind, frame, draw, slice
HAVING total_ms >= 1
ORDER BY kind, frame, draw DESC, total_ms DESC
LIMIT 90;

-- 8b. The frames the RenderThread drew on its own in each whole transform (n as in 6): how many, after which of the
--     transform's frames the first and the longest came, and how long they took, with the pipeline compiles and
--     texture uploads inside them. A transform that had none has no row.
SELECT
  o.kind,
  (SELECT COUNT(*) FROM mv_transforms AS t WHERE t.kind = o.kind AND t.gap_id <= o.gap_id) AS n,
  COUNT(*) AS own_draws,
  MIN(o.idx) AS first_after_frame,
  ROUND((MIN(o.ts) - o.transform_ts) / 1e6, 1) AS first_ms_after_start,
  ROUND(SUM(o.dur) / 1e6, 1) AS total_ms,
  ROUND(MAX(o.dur) / 1e6, 1) AS longest_ms,
  (SELECT l.idx FROM mv_own_draws AS l WHERE l.gap_id = o.gap_id ORDER BY l.dur DESC LIMIT 1)
    AS longest_after_frame,
  (SELECT ROUND(COALESCE(SUM(c.dur), 0) / 1e6, 1) FROM mv_own_draws AS l
   JOIN slice AS c ON c.track_id = l.track_id AND c.ts >= l.ts AND c.ts < l.ts + l.dur
     AND c.name = 'CreateGraphicsPipeline'
   WHERE l.gap_id = o.gap_id) AS compile_ms,
  (SELECT ROUND(COALESCE(SUM(u.dur), 0) / 1e6, 1) FROM mv_own_draws AS l
   JOIN slice AS u ON u.track_id = l.track_id AND u.ts >= l.ts AND u.ts < l.ts + l.dur
     AND u.name GLOB 'Texture upload*'
   WHERE l.gap_id = o.gap_id) AS upload_ms
FROM mv_own_draws AS o
GROUP BY o.kind, o.gap_id
ORDER BY o.kind, o.gap_id;

-- 9. What the main thread did in one frame of one transform, by the n and frame that 6 or 7 name (here the third
--    opening's frame 1; change the two numbers): its slices down to Compose's phases, the layouts and compositions
--    inside them, and binder calls, longest first.
SELECT
  d.depth,
  d.name AS slice,
  ROUND(d.dur / 1e6, 2) AS ms
FROM (
  SELECT ts, main_dur FROM mv_transform_frames
  WHERE kind = 'open' AND idx = 1
    AND gap_id = (SELECT gap_id FROM mv_transform_frames WHERE kind = 'open' GROUP BY gap_id ORDER BY gap_id
                  LIMIT 1 OFFSET 2)
) AS f
JOIN mv_main_frames AS m ON m.ts = f.ts
JOIN slice AS root ON root.id = m.id
JOIN slice AS d ON d.track_id = root.track_id AND d.ts >= f.ts AND d.ts < f.ts + f.main_dur AND d.depth BETWEEN 1 AND 12
WHERE d.dur >= 300000
ORDER BY d.dur DESC
LIMIT 60;
