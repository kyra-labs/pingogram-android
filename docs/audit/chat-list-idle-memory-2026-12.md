# Idle chat list memory, December 2026

Date: 2026-12-19 · Code at `44aa869a5` (`main`, after the v2.8.0 release) · Read-only: no code, test, budget or baseline
was changed.

Scope: what in the code most likely holds the graphics and native memory of the chat list left idle, and how to
find out on the phone. `docs/PERFORMANCE.md` §1 budgets 120 MB PSS; the phone shows 230–267 MB. The v2.7.0
`ChatListIdleMemoryBenchmark` median of 261 MB split into graphics 95, native heap 84, code 38, Java heap 33 and
system 5 (`MeminfoMetric`'s rows of `dumpsys meminfo`'s App Summary). Nothing below is measured: each part is read
from the code, with arithmetic where the code fixes a size, and section 3 lists the runs that would settle it. The
budget itself is for an ADR the owner decides. Section 5 adds the phone's answers (2026-12-20).

## 1. Graphics (95 MB)

The App Summary's Graphics row is the sum of three rows of the detailed table: `Gfx dev`, `EGL mtrack` (graphic
buffers mapped by the process: the window's surface buffers and hardware bitmaps) and `GL mtrack` (the GPU driver's
own allocations: the renderer's textures, glyph atlases and caches). The code points at three holders.

- **The window's surface buffers.** Not configured by the app. Each buffer is width × height × 4 bytes: 10.1 MB at
  1080 × 2340 (the S24 Ultra's default FHD+) and 18.0 MB at 1440 × 3120 (QHD+). Two to three buffers make 20–30 MB at
  FHD+ or 36–54 MB at QHD+. This is likely the largest single part, and it scales with the resolution setting.
- **The renderer's GPU caches** (HWUI's Skia resource cache: textures of bitmaps it uploaded, the glyph atlas,
  layers). Sized by the platform from the display, not by the app. Unknown from code.
- **Hardware bitmaps through Coil.** `ImageLoaderModule` caps the memory cache at the smaller of two full screens of
  ARGB_8888 pixels (`2 × 4 × width × height` of the largest window) and a quarter of the memory class: about 20 MB at
  FHD+, 36 MB at QHD+. Coil decodes hardware bitmaps (`allowHardware(true)`), and masked avatars are copied to
  `HARDWARE` too (`AvatarMask.kept`). At idle the chat list asks for little of that: each row's avatar is
  `photo.small` decoded at the avatar's own size (48 dp, about 130–150 px a side, 70–90 KB), and the list composes a
  screen of rows plus at most half a screen (`MAX_AHEAD` 8) ahead, so about 20–30 avatars with the story rings: 2–3
  MB. The cache is trimmed to a quarter only when the UI hides (`trimWhenUiHidden`).
- **Not on the idle chat list:** no offscreen layer (the folder bar draws its fades over an opaque bar instead of
  `fadingEdges`' offscreen layer; `FolderSlide` uses `ModulateAlpha`), no `RenderEffect` or blur, no wallpaper, no
  animated sticker or custom emoji in the rows.

## 2. Native heap (84 MB)

Since Android 8 a software bitmap's pixels live in the native heap, so this row holds TDLib and the software bitmaps.

- **TDLib.** One client per signed-in account, all started as the process starts (`Accounts.start` reads the
  registry and starts every slot; at most 3 accounts, 4 with Premium). Each keeps its own in-memory chats, users,
  groups and loaded messages, and its SQLite databases' page caches: the app turns on the file, chat-info and message
  databases (`TdlibParameters`). The app sets no memory-related option: its `setOption` calls are only the
  notification group limits (25 groups, 10 each), `online` and one contact option. The most likely large native
  user, and the one the code cannot size. `docs/PERFORMANCE.md` §1 notes the budgets are for one account and extra
  accounts are not measured yet.
- **Software bitmaps.** The blurred minithumbnails (`LruCache` of 256 entries, about 6 KB each, at most about 1.6 MB,
  emptied when the UI hides). The sticker caches (8 MB of parsed animations, 8 MB of first frames) fill only where
  stickers show, not on the chat list. A masked avatar stays software only where its copy to `HARDWARE` fails.
- **The renderer's CPU side and the font.** Skia's CPU caches, and the variable font's typefaces: about 30 type
  styles are made at start (`warmUpGoogleSansFlex`), kept in an unbounded map keyed by their variation settings. The
  font file itself is mapped from the APK, counted under `.ttf mmap`, not here. Unknown from code, likely small.
- **Not at start:** calls (NTgCalls and WebRTC are made on the first call), ExoPlayer, MediaSession and WebView.

## 3. Measurement plan (the S24 Ultra, `benchmarkRelease`)

`benchmarkRelease` is profileable and not debuggable, package `dev.kyralabs.pingogram`. For each run: the account
signed in as for the release runs, a cold start to the chat list, 10 s idle, then the commands. Note how many accounts
are signed in and the display resolution (Settings → Display → Screen resolution); both change the answer.

| # | Command | What it answers |
|---|---|---|
| 0 | `adb shell wm size`; `adb shell wm density`; `adb shell getprop dalvik.vm.heapgrowthlimit` | The inputs of the arithmetic above: buffer size, avatar size, Coil's cap |
| 1 | `adb shell dumpsys meminfo dev.kyralabs.pingogram` | The detailed rows behind the summary: `EGL mtrack` (buffers and hardware bitmaps) against `GL mtrack` (GPU driver), `Native Heap`, and `.so mmap` / `.dex mmap` / `.oat mmap` for code |
| 2 | `adb shell dumpsys gfxinfo dev.kyralabs.pingogram` | The renderer's own memory: its CPU and GPU caches by kind (textures, glyphs, layers) and their total |
| 3 | `adb shell dumpsys SurfaceFlinger`, the "GraphicBufferAllocator buffers" list, lines naming `dev.kyralabs.pingogram` | The window's buffers: how many, their size, their total |
| 4 | Runs 1–3 again at the other screen resolution | What of graphics scales with the screen (buffers and caches sized from it) |
| 5 | Press Home, wait 10 s, run 1 again | What leaving the UI frees: the window's buffers, the renderer's caches and the app's own trims (Coil to a quarter, minithumbnails, stickers, unwatched chat histories). What stays is TDLib, code and the Java heap |
| 6 | Perfetto heapprofd from the start, below | The native heap by call stack: how much was allocated by `libtdjni.so` (TDLib), by `libhwui.so`, by the font and by bitmaps |
| 7 | Perfetto Java heap dump with smaps, below | Every `android.graphics.Bitmap` with its native size, the Java heap by class, and the per-mapping table `showmap` would give |

**6. Native heap by call stack.** heapprofd profiles a profileable app on Android 10 and later; started before the
app, it records from the process's first allocation. Save as `heap.pbtxt`:

```
buffers { size_kb: 131072 fill_policy: DISCARD }
data_sources {
  config {
    name: "android.heapprofd"
    heapprofd_config {
      process_cmdline: "dev.kyralabs.pingogram"
      sampling_interval_bytes: 4096
      shmem_size_bytes: 8388608
      block_client: true
    }
  }
}
duration_ms: 30000
```

```bash
adb shell am force-stop dev.kyralabs.pingogram
```

```bash
adb shell perfetto --txt -c - -o /data/misc/perfetto-traces/native-heap.pftrace --background < heap.pbtxt
```

```bash
adb shell monkey -p dev.kyralabs.pingogram -c android.intent.category.LAUNCHER 1
```

After 30 s: `adb pull /data/misc/perfetto-traces/native-heap.pftrace`, open it in ui.perfetto.dev and read
"Unreleased malloc size" by call stack, grouped by library.

**7. Java heap and mappings.** Perfetto's Java heap dump takes a profileable app (Android 12 and later on a user
build); `dump_smaps` adds each mapping's size, as `showmap` would. `showmap` itself needs root. Save as
`java-heap.pbtxt`:

```
buffers { size_kb: 262144 fill_policy: DISCARD }
data_sources {
  config {
    name: "android.java_hprof"
    java_hprof_config {
      process_cmdline: "dev.kyralabs.pingogram"
      dump_smaps: true
    }
  }
}
duration_ms: 10000
```

```bash
adb shell perfetto --txt -c - -o /data/misc/perfetto-traces/java-heap.pftrace < java-heap.pbtxt
```

Run it with the app idle on the chat list, then pull the trace as in 6. In the trace processor, the bitmaps:

```sql
SELECT COUNT(*) AS bitmaps, SUM(o.native_size) / 1048576.0 AS native_mb
FROM heap_graph_object AS o JOIN heap_graph_class AS c ON o.type_id = c.id
WHERE c.name = 'android.graphics.Bitmap' AND o.reachable;
```

The section titles that runs 2 and 3 print differ between Android versions; they were not checked on this phone. If
either trace comes back without its data (an older Android, or a build the phone does not accept as profileable),
the next best is run 1 with run 5, which still separates what the UI holds from what TDLib and the code hold.

## 4. What would decide the fix

- Most of graphics in `EGL mtrack` and sized like the window's buffers: the screen's own cost, the same for any
  Compose app at that resolution; the budget would need to name a resolution.
- A large `GL mtrack` or large GPU caches in gfxinfo: the renderer's caches, which trim when the UI hides.
- Native heap mostly under `libtdjni.so`: TDLib's own caches and databases, per account. The levers would be TDLib's
  options and how many accounts start at once, which are decisions for the owner.
- Many or large bitmaps in run 7 that the chat list does not show: a cache holding more than the screen needs.

## 5. Phone results (2026-12-20)

The S24 Ultra (Android 17, 1440×3120, density 535, `dalvik.vm.heapgrowthlimit` 256m), `benchmarkRelease` of `main` at
`7fa6d7530`, the owner's accounts as for the release runs. Runs 0–3 and 5–7 of section 3; run 4 was left out, as the
owner's phone settings are not changed. A cold start to the chat list, then 10 s idle:

| `dumpsys meminfo` App Summary (PSS, MB) | Chat list | 10 s after Home |
|---|---|---|
| Graphics | 93.6 | 13.2 |
| Native heap | 63.9 | 65.7 |
| Code | 32.3 | 31.9 |
| Java heap | 19.6 | 19.1 |
| System, stack, other | 11.6 | 18.2 |
| Total | 220.9 | 148.0 |

- **Graphics is the screen's own cost.** `EGL mtrack` 73.2 MB is exactly what gralloc holds for the app: the window's
  four 1440 (stride 1472) × 3120 RGBA buffers, 17.9 MB each and 71.8 MB together, plus nine 160×160 hardware bitmaps
  (avatars, 1.1 MB). `GL mtrack` is 18.3 MB, of which the renderer's GPU caches are 11.6 MB (5.7 MB purgeable: render
  targets 1.4, textures 4.1, buffer objects 0.5) and its CPU caches 0.5 MB. Home frees the four buffers and part of
  the caches (`EGL mtrack` 1.1, `GL mtrack` 11.4).
- **Native heap, by call stack** (heapprofd from the process's start to 36 s, sampled every 4 KB): 48.9 MB not freed,
  of which TDLib (`libtdjni.so`) 26.6, the renderer (`libhwui.so`, outside bitmaps and text) 12.6, bitmaps 4.8, fonts
  and text 3.1, ART 1.8. The allocator's own overhead makes up the rest of the 64 MB that meminfo counts. The library
  is stripped, so which of TDLib's caches holds its share is not visible.
- **Java heap** (heap dump): 27.6 MB reachable in 505,000 objects; 45 bitmaps with 3.4 MB of native pixels, about what
  the chat list shows. Strings are the largest class (4.5 MB, 110,000 of them). The release build's class names are
  obfuscated, so the heap does not split by module.

What this decides, by section 4: the first case. About 72 of the 94 MB of graphics are window buffers whose size and
number the system sets for a 1440×3120 screen at 120 Hz, the same for any app drawn there. §1's 120 MB cannot be met
at this resolution without them, so a budget needs to name the resolution or leave the window's buffers out. TDLib's
27 MB is per process with the owner's accounts; levers on it (TDLib's options, accounts started at once) are the
owner's decisions. Nothing here asks for a fix in the app's own code. The heap dumps were read on the PC and deleted.
