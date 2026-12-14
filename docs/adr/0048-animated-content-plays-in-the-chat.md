# 0048. Animated content plays in the chat

- Status: accepted (owner, 2026-12-02); video stickers decided again (owner, 2026-12-03)
- Concerns `docs/adr/0008-lottie-for-animated-stickers.md` (line 60), `docs/PERFORMANCE.md` §4 (lines 319–321) and
  §6 (lines 432–434), `docs/DESIGN_SYSTEM.md` (the Power saving row, line 640): GIFs and WebM video stickers, which
  show as stills today.

## Context

Two kinds of animated content stand still in a conversation:

- **GIFs.** Telegram sends them as MP4 animations (H.264, no sound). The bubble shows a still with a GIF badge and the
  media viewer plays it with Media3 (`docs/PERFORMANCE.md` §4).
- **Video stickers.** WebM, VP9, 512 × 512, about 3 seconds at 30 frames per second, with an optional alpha channel
  carried as a second VP9 stream in the Matroska BlockAdditions. Chats, the sticker panel and custom emoji show their
  thumbnail, because "playing them would need a video decoder per sticker" (ADR 0008).

The owner decided on 2026-12-02 that both play in the chat by default. This record measures how, on the owner's
Galaxy S24 Ultra (SM-S928B, Android 17, 120 Hz, on power), with the `fossBenchmarkRelease` build of a throwaway
prototype on `main` at `a0e268448`. The prototype was never pushed and is deleted; production code comes in separate
pull requests.

What Telegram's own Android app (13.4.2) visibly does, on the same phone and chats, observed on screen only: a GIF plays
in its bubble, muted and looping, with a small GIF badge in its corner; three video stickers on one screen all animate
at once.

### Method

- GIFs: Saved Messages, where up to three GIF bubbles are on screen (720 × 720 at 30 fps, 640 × 480 at 24 fps). Each
  bubble hosted one Media3 `ExoPlayer` on a `TextureView`-backed surface, muted, looping, with decoder fallback on. To
  test more players than the chat has GIFs, a bubble could host a grid of N independent players of the same file.
- Video stickers: a chat with dozens of them, about four on screen. A `StickerAnimationDecoder` for WebM fed the
  existing sticker pipeline (`AnimatedStickers`, two render threads, 8 slots, 30 fps): its own Matroska reader, one
  `MediaCodec` for the colour stream and one for the alpha stream, both in ByteBuffer mode, and a per-pixel conversion
  to the sticker's bitmap. The decoder was either the hardware one (`c2.qti.vp9.decoder`) or the platform's software
  one (`c2.android.vp9.decoder`).
- Frames: `dumpsys gfxinfo` as in the smoothness audit (§6.2), five scroll runs of six flings out and five back.
  Memory: `dumpsys meminfo` total PSS. CPU: `top`, percent of one core. Temperature: the battery's, every 30 s for
  5 minutes, four windows back to back with no active cooling.

### GIFs, measured

Scrolling Saved Messages, five runs each:

| | Frames | Janky | P50 | P90 | P99 | Worst frame |
|---|---|---|---|---|---|---|
| Stills (today) | 6,747 | 0.79% | 6 ms | 8 ms | 10 ms | 22 ms |
| Playing inline | 6,846 | 1.67% | 6 ms | 9 ms | 14 ms | 85 ms |

43 decoders were created over the five runs, at most 6 playing at once, none failed. The prototype built and released
each player on the main thread as its bubble came and went: that is where the 85 ms frame comes from.

Players at once, standing on one screen:

| Players | Decoders | Dropped video frames | PSS | CPU |
|---|---|---|---|---|
| 0 (stills) | — | — | 424 MB | 1% |
| 3 | 3 hardware | 0 | 413 MB | 70% |
| 6 | hardware | 0 | 417 MB | 85% |
| 12 | 12 hardware | 0 | 554 MB | 149% |
| 15 | hardware | 0 | 590 MB | 138% |
| 18 | 16 hardware, 2 software | 0 | 644 MB | 153% |
| 27 | 16 hardware, 11 software | 460 in about 12 s | not readable | — |
| 48 | 16 hardware, 32 software | 397 in about 12 s | not readable | — |
| 64 | — | — | — | the app stopped responding |

- The phone declares 16 concurrent hardware H.264 decoders (`/vendor/etc/media_codecs.xml`); the measurement agrees.
  Past them Media3 falls back to the software decoder without an error, and from 27 players frames drop.
- With 64 players, leaving the chat released them all on the main thread and the app stopped responding (ANR after
  10 s).
- One `ExoPlayer` per GIF costs about 11–12 MB of PSS each beyond the first few, most of it Java heap.
- Temperature over 5 minutes: with stills the battery cooled from 34.9 to 32.5 °C and later from 34.2 to 32.1 °C;
  with three GIFs playing it held at 32.5 → 32.4 °C.

### Video stickers, measured

About four stickers on screen, each 512 × 512 at 30 fps drawn at 542 px:

| | Thumbnails (today) | (a) Hardware decoders | (b) Platform software decoder |
|---|---|---|---|
| Decode and convert, per frame | — | 27.4 ms, worst 178 ms | 27.7 ms, worst 80 ms |
| Frames shown in 8 s, all stickers | — | 360 | 480 |
| CPU | 2.5% | 128% | 126–141% |
| PSS | 344 MB | 368 MB | 376 MB |
| Scroll, janky frames (five runs) | 0.99% | 1.75% | 0.69% |
| Scroll, P99 / worst frame | 10 / 19 ms | 17 / 65 ms | 9 / 42 ms |
| Decoder failures in the scroll runs | — | 157 could not be created | 0 |
| APK size added | 0 | 0 | 0 |

- **(a) Two hardware decoders per sticker does not work.** The phone declares 6 concurrent hardware VP9 decoders, so
  three stickers with alpha use them all; 157 decoder creations failed in five scroll runs, and scrolling got worse.
  In ByteBuffer mode the hardware decoder was no faster per frame than the software one.
- **(b) The platform's software decoder works, slowly.** It adds nothing to the APK. Four stickers shared 60 frames
  per second, so each played at about 15 fps, not 30: at 27.7 ms a frame, one render thread carries one sticker at
  30 fps. Scrolling was not affected. Four playing stickers raised the battery from 32.3 to 34.0 °C in 5 minutes.
- **A video playing at the same time kept its decoder.** With the stickers' decoders held open (hardware, then
  software), three GIFs in another chat still got hardware H.264 decoders, with no error and no dropped frame. A VP9
  video would compete with option (a) for the same 6 decoders; that was not tried.
- **A bundled libvpx was not measured.** No native library goes into the repo without the owner (`CLAUDE.md`, "Ask the
  owner before"), so its speed and its APK size per ABI are unknown; like rlottie in ADR 0008 it would need an NDK
  build for each ABI and a CI workflow. The APK budget is 53 MB for arm64 (`docs/PERFORMANCE.md` §1, line 23).
- The outside pull request #1189 takes the same route as (b), without a frame cache. Its code was not used or run.

### Video stickers on the CPU, measured

The sticker decoder of point 3, timed on the same phone with a 512 × 512, 30 fps WebM sticker with alpha: both
streams through `c2.android.vp9.decoder` to memory, then converted to an ARGB bitmap on the CPU, two stickers at once
on two threads, 270 frames each after a warm-up loop, on 2026-12-03. Milliseconds per frame, mean / worst; the
budget at 30 fps is 33.3 ms:

| | Decode both streams | Copy the planes | Convert | `setPixels` | Whole frame, mean |
|---|---|---|---|---|---|
| Sticker 1 | 9.4 / 27.2 | 0.1 / 0.6 | 17.6 / 31.8 | 0.2 / 0.4 | 27.4 |
| Sticker 2 | 11.6 / 23.0 | 0.2 / 1.6 | 20.1 / 40.8 | 0.2 / 1.0 | 32.1 |

- Converting each pixel straight from the decoder's buffers (`ByteBuffer.get(index)`) took 76.5 ms a frame, worst
  115.8 ms: those buffers are slow to read byte by byte. Copying each plane once in bulk first takes 0.1–0.2 ms.
- No zero-copy path: the decoder writes YV12 (`0x32315659`) even into an `ImageReader` that asks for RGBA_8888, and
  `Bitmap.wrapHardwareBuffer` gives a hardware bitmap only for RGBA-class formats (HWUI's `createImageInfo`).

### What was not measured

- **Transparency.** Every video sticker in the test chat is an opaque rectangle, so a transparent edge was never on
  screen. Colours matched the official app, and one letterboxed sticker shows the same black bars there.
- The sticker panel and custom emoji: the prototype opened those paths, but only the chat was measured.
- A group with many different GIFs: Saved Messages has three on a screen; more players were the same file repeated.
- The 30 fps cap for GIFs: the test files run at 24 and 30 fps, and the prototype did not limit the rate.
- Power saving and the auto-download rules were not wired into the prototype.
- The prototype's own faults, which production code must not repeat: players built and released on the main thread;
  a conversion bug that left some stickers blank (16 errors in the software scroll runs); a first frame that opens
  and closes its decoders each time.
- One phone, a flagship. The reference device of `docs/PERFORMANCE.md` §1 is a 2022 mid-range phone.

## Decision

1. **Both play in the chat by default**: GIFs in their bubbles and video stickers in the conversation. The sticker
   panel and custom emoji keep their stills until they are measured on their own: a panel shows 15–20 stickers at
   once, which a cap of two cannot serve.
2. **GIFs: hardware H.264 through Media3 or `MediaCodec`, muted and looping, at most 4 playing at once.**
   - A GIF plays once auto-download has fetched its file; inline play never starts a download of its own.
   - The cap is 4 or the device's concurrent hardware H.264 decoders less 2
     (`MediaCodecInfo.CodecCapabilities.getMaxSupportedInstances`), whichever is lower, so a phone with fewer decoders
     keeps two for the media viewer, video messages and calls. On the S24 that is 4, leaving 12 of its 16, well under
     the 12 at which memory had grown by 130 MB. A GIF over the cap shows its still and badge.
   - Players are built, prepared and released off the main thread and reused, never created during a fling: a GIF
     starts once its bubble has rested on screen.
   - Each player uses small buffers, or one `MediaCodec` loop replaces `ExoPlayer`, so that a player costs far less
     than the 11–12 MB measured.
3. **Video stickers: the platform's software VP9 decoder (`c2.android.vp9.decoder`), converted to a bitmap on the
   CPU, on Android 10 (API 29) and later, at most 2 playing at once** (owner, 2026-12-03).
   - Below API 29, and on a phone without `c2.android.vp9.decoder`, a video sticker shows its still (its thumbnail or
     first frame) and nothing is decoded: those versions were not measured, and the margin on the S24 is too thin to
     assume they keep up.
   - Behind `StickerAnimationDecoder`, the decoder writes to memory. Each frame's planes are copied once in bulk into
     arrays kept from frame to frame, then converted from the arrays (BT.601, the alpha stream's luma as alpha) into
     the sticker's bitmap. Never from the decoder's buffers: per pixel, that is more than twice the frame budget.
   - At most 2 play at once, because two is what was measured: together they use 27.4 and 32.1 ms of their 33.3 ms
     frames. Every other sticker shows its first frame or its still, and starts playing when one of the two stops or
     leaves the screen. Raising the cap needs a new measurement.
   - A late frame is dropped, never queued: the sticker keeps its last frame and moves on to the newest one. A sticker
     that keeps missing its budget plays at 15 fps.
   - Decoding and conversion run off the main thread and off the system's RenderThread. The autoplay and power saving
     settings of point 5 apply.
   - A Macrobenchmark scrolls a chat with two video stickers playing and records frame timing, with no budget, so a
     regression shows; the owner records its baseline on the S24.
   - Transparency is checked on screen with a sticker pack that has transparent edges before video stickers ship.
   - Small targets (custom emoji, panel cells) cache their decoded frames, so a loop is decoded once.
   - Hardware decoders are not used for stickers, and the colour and alpha planes are not combined on the GPU: no
     zero-copy path exists (above), and drawing YUV with GL would be a new decision.
   - No bundled libvpx: it would add a native library and APK size per ABI. It is considered again, as an owner
     decision, only if the platform decoder is too slow.
4. **Shared rules**: playback pauses off screen (the sticker pipeline's rule of a frame not drawn within 250 ms; for a
   GIF, less than a fifth of the bubble in the window) and when the window loses focus; a GIF holds its frame from Back
   while its conversation leaves (`0049-chat-list-under-the-conversation.md`); at most 30 frames per second; reduced
   motion shows stills.
5. **Power saving**: "Stop autoplay" also stops GIFs in the chat, and "Stop animated stickers and emoji" also stops
   video stickers. Both are on with Battery Saver by default, as today.

## Consequences

- No new dependency, no native code and no APK growth with these choices.
- Memory: about 45 MB more at worst for four GIFs with the prototype's players, less with small buffers; about 30 MB
  for four video stickers, less for two, plus under 2 MB a playing sticker for its copied planes and pixel array.
- CPU and heat: three GIFs cost about 70% of one core and no measurable heat. Two playing video stickers keep their
  threads busy for most of each frame (27.4 and 32.1 ms of 33.3 ms), and the prototype's four warmed the phone by
  1.7 °C in 5 minutes: the cap stays at two, and a late frame is dropped.
- Scrolling: no cost for stickers decoded off the main thread; for GIFs the cost depends on keeping player set-up off
  the main thread, which the scroll benchmark must confirm before release.
- No mid-range phone is available to measure on. The caps follow each device's own decoder count, the scroll
  benchmark on the S24 gates each pull request, and Power saving turns all of it off.
- These lines change in the pull requests that implement each part, with the code (not in this record):
  - `docs/adr/0008-lottie-for-animated-stickers.md` line 60: "**WebM video stickers** keep their thumbnail: playing
    them would need a video decoder per sticker."
  - `docs/PERFORMANCE.md` §4, lines 319–321: "There is no GIF or animated WebP decoder: Telegram sends GIFs as MP4
    animations, shown in the bubble as a still with a GIF badge and played by Media3 in the media viewer, …", and the
    "max 8 concurrently animating items" of lines 317–318, which gains the two caps above.
  - `docs/PERFORMANCE.md` §6, lines 432–434: "videos and GIFs in the media viewer wait for a tap".
  - `docs/DESIGN_SYSTEM.md` line 640, the Power saving row, and the bubble and sticker rows of §6 that describe stills.
  - `docs/PERFORMANCE.md` §8 (Storage & size) has no line about GIFs or video stickers and stays as it is unless a
    native decoder is added.
