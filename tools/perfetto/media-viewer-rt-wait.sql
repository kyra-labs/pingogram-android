-- What the RenderThread costs each opening and closing of the media viewer, in a trace recorded with
-- tools/perfetto/media-viewer.sh (docs/PERFORMANCE.md §9, "Opening and closing media"; ADR 0053): the main thread's
-- time waiting for it (postAndWait: the main thread hands over a frame and sleeps until the RenderThread has taken
-- it, so a busy RenderThread lengthens the main thread's frame), the pipelines it compiled, the textures it uploaded,
-- the offscreen layers it drew and the frames it drew on its own. To run it all:
--   python3 tools/perfetto/summarize.py TRACE tools/perfetto/media-viewer-rt-wait.sql > rt-wait.txt
-- Each numbered query also runs alone after the setup (everything above query 1), as in media-viewer-gaps.sql.
-- "Window" = one opening or closing: from the input that started it (the tap's or back's deliverInputEvent on the main
-- thread) to the end of its transform (overlayEnter / overlayExit), or of its openMedia / closeMedia section where the
-- trace has no transform for it. n counts the openings (then the closings) in order.
-- What the slices are, from HWUI and Skia: "CreateGraphicsPipeline" is a Vulkan pipeline compiled on a cache miss
-- (no rows on a phone that renders with OpenGL); "Texture upload… WxH" is a bitmap or a clip mask sent to the GPU;
-- "drawLayer [name] W x H" is an offscreen layer drawn again; "prepareAndDraw" is a frame the RenderThread draws by
-- itself, not one the main thread sent ("DrawFrames").

DROP VIEW IF EXISTS rw_window;
CREATE VIEW rw_window AS
SELECT
  s.id AS window_id,
  CASE s.name WHEN 'openMedia' THEN 'open' ELSE 'close' END AS kind,
  ROW_NUMBER() OVER (PARTITION BY s.name ORDER BY s.ts) AS n,
  COALESCE((SELECT MAX(i.ts) FROM slice AS i JOIN thread_track AS tt ON i.track_id = tt.id JOIN thread USING (utid)
            JOIN process USING (upid)
            WHERE process.name LIKE 'dev.kyralabs.pingogram%' AND thread.is_main_thread
              AND i.name LIKE 'deliverInputEvent%' AND i.ts <= s.ts AND i.ts > s.ts - 300000000), s.ts) AS start_ts,
  COALESCE((SELECT t.ts + t.dur FROM slice AS t
            WHERE t.name = CASE s.name WHEN 'openMedia' THEN 'overlayEnter' ELSE 'overlayExit' END
              AND t.ts >= s.ts AND t.ts < s.ts + 2000000000 ORDER BY t.ts LIMIT 1), s.ts + s.dur) AS end_ts
FROM slice AS s
WHERE s.name IN ('openMedia', 'closeMedia');

-- The app's slices this file reads, once, each with its window: the main thread's waits, and on any thread the
-- compiles, uploads, layers and the RenderThread's own draws and the frames the main thread sent it.
DROP TABLE IF EXISTS rw_event;
CREATE TABLE rw_event AS
SELECT
  w.window_id,
  w.kind,
  w.n,
  w.start_ts,
  e.id,
  e.parent_id,
  e.track_id,
  e.ts,
  e.dur,
  e.name,
  thread.name AS tname,
  CASE
    WHEN e.name = 'postAndWait' THEN 'wait'
    WHEN e.name = 'CreateGraphicsPipeline' THEN 'compile'
    WHEN e.name GLOB 'Texture upload*' OR e.name GLOB 'CPU -> gralloc transfer*' THEN 'upload'
    WHEN e.name GLOB 'drawLayer *' THEN 'layer'
    WHEN e.name GLOB 'prepareAndDraw*' THEN 'own draw'
    ELSE 'sent draw'
  END AS what
FROM rw_window AS w
JOIN slice AS e ON e.ts >= w.start_ts AND e.ts < w.end_ts
JOIN thread_track AS tt ON e.track_id = tt.id
JOIN thread USING (utid)
JOIN process USING (upid)
WHERE process.name LIKE 'dev.kyralabs.pingogram%'
  AND ((thread.is_main_thread AND e.name = 'postAndWait')
    OR e.name = 'CreateGraphicsPipeline'
    OR e.name GLOB 'Texture upload*'
    OR e.name GLOB 'CPU -> gralloc transfer*'
    OR e.name GLOB 'drawLayer *'
    OR (thread.name = 'RenderThread' AND (e.name GLOB 'prepareAndDraw*' OR e.name GLOB 'DrawFrame*')));

-- 1. Each opening and closing: the main thread's waits for the RenderThread (how many, their sum, the longest), the
--    frames the RenderThread drew on its own, the pipelines compiled, the textures uploaded and the offscreen layers
--    drawn, with the time each took. ADR 0053 asks for no compile after the first opening and closing, and for no
--    upload or layer of the photo's size in any.
SELECT
  w.kind,
  w.n,
  ROUND((w.end_ts - w.start_ts) / 1e6, 1) AS window_ms,
  SUM(e.what = 'wait') AS waits,
  ROUND(COALESCE(SUM(CASE WHEN e.what = 'wait' THEN e.dur END), 0) / 1e6, 1) AS wait_ms,
  ROUND(COALESCE(MAX(CASE WHEN e.what = 'wait' THEN e.dur END), 0) / 1e6, 1) AS longest_wait_ms,
  SUM(e.what = 'own draw') AS own_draws,
  SUM(e.what = 'compile') AS compiles,
  ROUND(COALESCE(SUM(CASE WHEN e.what = 'compile' THEN e.dur END), 0) / 1e6, 1) AS compile_ms,
  SUM(e.what = 'upload') AS uploads,
  ROUND(COALESCE(SUM(CASE WHEN e.what = 'upload' THEN e.dur END), 0) / 1e6, 1) AS upload_ms,
  SUM(e.what = 'layer') AS layers,
  ROUND(COALESCE(SUM(CASE WHEN e.what = 'layer' THEN e.dur END), 0) / 1e6, 1) AS layer_ms
FROM rw_window AS w
LEFT JOIN rw_event AS e ON e.window_id = w.window_id
GROUP BY w.window_id
ORDER BY w.kind DESC, w.n;

-- 2. The main thread's waits of 2 ms or more, longest first: when (after the input), how long, and what the
--    RenderThread was doing meanwhile: the draw it was in (one the main thread sent, "DrawFrames", usually the frame
--    before; or one of its own, "prepareAndDraw") and the compiles and uploads that overlap the wait.
WITH overlap AS (
  SELECT
    w.window_id,
    w.id AS wait_id,
    d.name,
    ROW_NUMBER() OVER (
      PARTITION BY w.window_id, w.id
      ORDER BY MIN(d.ts + d.dur, w.ts + w.dur) - MAX(d.ts, w.ts) DESC
    ) AS rank
  FROM rw_event AS w
  JOIN rw_event AS d ON d.window_id = w.window_id AND d.what IN ('own draw', 'sent draw')
    AND d.ts < w.ts + w.dur AND d.ts + d.dur > w.ts
  WHERE w.what = 'wait' AND w.dur >= 2000000
)
SELECT
  w.kind,
  w.n,
  ROUND((w.ts - w.start_ts) / 1e6, 1) AS at_ms,
  ROUND(w.dur / 1e6, 1) AS wait_ms,
  o.name AS render_thread_in,
  (SELECT ROUND(COALESCE(SUM(MIN(c.ts + c.dur, w.ts + w.dur) - MAX(c.ts, w.ts)), 0) / 1e6, 1) FROM rw_event AS c
   WHERE c.window_id = w.window_id AND c.what = 'compile' AND c.ts < w.ts + w.dur AND c.ts + c.dur > w.ts)
    AS compile_ms,
  (SELECT ROUND(COALESCE(SUM(MIN(u.ts + u.dur, w.ts + w.dur) - MAX(u.ts, w.ts)), 0) / 1e6, 1) FROM rw_event AS u
   WHERE u.window_id = w.window_id AND u.what = 'upload' AND u.ts < w.ts + w.dur AND u.ts + u.dur > w.ts)
    AS upload_ms
FROM rw_event AS w
LEFT JOIN overlap AS o ON o.window_id = w.window_id AND o.wait_id = w.id AND o.rank = 1
WHERE w.what = 'wait' AND w.dur >= 2000000
ORDER BY w.dur DESC
LIMIT 60;

-- 3. Each pipeline compile: when, how long, in which kind of frame (one the main thread sent, one the RenderThread
--    drew on its own, or neither), the three slices it ran under (outermost first: the draw operation is the last),
--    and how long the main thread waited for the RenderThread while it ran.
SELECT
  c.kind,
  c.n,
  ROUND((c.ts - c.start_ts) / 1e6, 1) AS at_ms,
  ROUND(c.dur / 1e6, 1) AS compile_ms,
  COALESCE((SELECT CASE d.what WHEN 'own draw' THEN 'its own' ELSE 'the main thread''s' END FROM rw_event AS d
            WHERE d.window_id = c.window_id AND d.what IN ('own draw', 'sent draw') AND d.track_id = c.track_id
              AND d.ts <= c.ts AND d.ts + d.dur >= c.ts + c.dur
            ORDER BY d.what LIMIT 1), 'none') AS draw,
  COALESCE(p3.name || ' > ', '') || COALESCE(p2.name || ' > ', '') || COALESCE(p1.name, '') AS under,
  (SELECT ROUND(COALESCE(SUM(MIN(w.ts + w.dur, c.ts + c.dur) - MAX(w.ts, c.ts)), 0) / 1e6, 1) FROM rw_event AS w
   WHERE w.window_id = c.window_id AND w.what = 'wait' AND w.ts < c.ts + c.dur AND w.ts + w.dur > c.ts)
    AS main_waited_ms
FROM rw_event AS c
LEFT JOIN slice AS p1 ON p1.id = c.parent_id
LEFT JOIN slice AS p2 ON p2.id = p1.parent_id
LEFT JOIN slice AS p3 ON p3.id = p2.parent_id
WHERE c.what = 'compile'
ORDER BY c.kind DESC, c.n, c.ts;

-- 4. The texture uploads by size, in openings then closings: on which thread, under which two slices, how many, in
--    how many of the openings (or closings), their sum and the longest. An upload of about the photo's size on the
--    RenderThread in nearly every frame of a transform is a clip mask drawn on the CPU; one on a decoder's thread is
--    a picture becoming a hardware bitmap.
SELECT
  u.kind,
  CASE
    WHEN u.name GLOB 'CPU*' THEN REPLACE(SUBSTR(u.name, INSTR(u.name, '(') + 1), ')', '')
    ELSE REPLACE(u.name, RTRIM(u.name, REPLACE(u.name, ' ', '')), '')
  END AS size,
  u.tname AS thread,
  COALESCE(p2.name || ' > ', '') || COALESCE(p1.name, '') AS under,
  COUNT(*) AS uploads,
  COUNT(DISTINCT u.n) AS in_how_many,
  ROUND(SUM(u.dur) / 1e6, 1) AS total_ms,
  ROUND(MAX(u.dur) / 1e6, 2) AS max_ms
FROM rw_event AS u
LEFT JOIN slice AS p1 ON p1.id = u.parent_id
LEFT JOIN slice AS p2 ON p2.id = p1.parent_id
WHERE u.what = 'upload'
GROUP BY u.kind, size, thread, under
ORDER BY u.kind DESC, total_ms DESC
LIMIT 60;

-- 5. The offscreen layers drawn again, by name and size ("drawLayer [name] W x H"), in openings then closings: how
--    many times, in how many of the openings (or closings), their sum and the longest. A layer of the photo's size
--    drawn in every frame of a transform is a clip, an alpha or an effect that needs a buffer.
SELECT
  l.kind,
  SUBSTR(l.name, 11) AS layer,
  COUNT(*) AS times,
  COUNT(DISTINCT l.n) AS in_how_many,
  ROUND(SUM(l.dur) / 1e6, 1) AS total_ms,
  ROUND(MAX(l.dur) / 1e6, 2) AS max_ms
FROM rw_event AS l
WHERE l.what = 'layer'
GROUP BY l.kind, layer
ORDER BY l.kind DESC, total_ms DESC
LIMIT 60;
