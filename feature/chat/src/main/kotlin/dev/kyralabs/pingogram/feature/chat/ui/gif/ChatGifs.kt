package dev.kyralabs.pingogram.feature.chat.ui.gif

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalWindowInfo
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.ui.trace.MarkWhen
import dev.kyralabs.pingogram.core.ui.trace.OpenChatTrace
import dev.kyralabs.pingogram.core.ui.trace.TeardownTrace
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused
import dev.kyralabs.pingogram.core.ui.transition.LocalAutoplay
import dev.kyralabs.pingogram.core.ui.transition.LocalCoverEntering
import dev.kyralabs.pingogram.core.ui.transition.LocalSurfacePlayback
import dev.kyralabs.pingogram.core.ui.transition.isReducedMotion
import dev.kyralabs.pingogram.core.ui.transition.rememberEnterSettled
import dev.kyralabs.pingogram.feature.chat.ui.ChatTransfers
import dev.kyralabs.pingogram.feature.chat.ui.TransferStates
import dev.kyralabs.pingogram.feature.chat.ui.collect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first

/**
 * The conversation's GIFs ([gifs]) and where each one's file is ([downloadedPath]), for its bubble
 * (`docs/adr/0048-animated-content-plays-in-the-chat.md`). The same instance from the conversation's first frame: its
 * GIFs come later, as state, so their coming recomposes the GIF bubbles that read them and nothing else.
 */
@Stable
internal class ChatGifs(
    private val files: TransferStates,
    gifs: InlineGifs? = null,
) {
    /** The GIFs playing in the conversation; null until set up and on a device that cannot play them. */
    var gifs: InlineGifs? by mutableStateOf(gifs)
        internal set

    /** Where GIF file [fileId] is once all of it is on the device; null until then. Reading it starts no download. */
    @Composable
    fun downloadedPath(fileId: Int): String? =
        (files.fileState(fileId) as? FileState.Downloaded)?.path?.ifEmpty { null }
}

/** The conversation's [ChatGifs]; null outside a conversation (previews), where GIFs keep their stills. */
internal val LocalChatGifs = staticCompositionLocalOf<ChatGifs?> { null }

/**
 * The [ChatGifs] of a conversation whose list is [listState] and whose files' states are in [transfers]. Its GIFs play
 * on the device's hardware H.264 decoder ([InlineGifCap]), looked up once per process ([lookup]), and are set up once
 * the conversation's way in has ended ([rememberEnterSettled], [LocalCoverEntering]), so none of it lands in the way
 * in's frames; none without such a decoder. No GIF starts while [listState] scrolls; all of them stop while the window
 * has no focus (or the message menu holds animations still), under reduced motion, and while power saving stops
 * autoplay ([LocalAutoplay]).
 */
@Composable
internal fun rememberChatGifs(
    listState: LazyListState,
    transfers: ChatTransfers,
    lookup: GifDecoderLookup = GifDecoderLookup.Device,
): ChatGifs {
    val files = transfers.collect()
    val chatGifs = remember(files) { ChatGifs(files) }
    val settled = rememberEnterSettled()
    val entering = LocalCoverEntering.current
    val decoder by produceState<HardwareDecoder?>(null, settled, entering, lookup) {
        if (!settled) return@produceState
        snapshotFlow { entering() }.first { !it }
        value = lookup.decoder()
    }
    val found = decoder?.takeIf { InlineGifCap.of(it.instances) > 0 }
    if (found != null) SetUpGifs(chatGifs, found, listState)
    return chatGifs
}

/** Sets [chatGifs]' GIFs up on decoder [found], and keeps them following the window, the list and the settings. */
@Composable
private fun SetUpGifs(
    chatGifs: ChatGifs,
    found: HardwareDecoder,
    listState: LazyListState,
) {
    MarkWhen(OpenChatTrace.GIFS_READY, true)
    val cap = InlineGifCap.of(found.instances)
    val scope = rememberCoroutineScope()
    val players = remember(found) { MediaCodecGifPlayers(found.name, Dispatchers.IO.limitedParallelism(cap)) }
    val enabled = LocalAutoplay.current && !isReducedMotion()
    // Turned off from the start where it is, so no GIF starts before the effect below runs.
    val gifs = remember(players, scope) { InlineGifs(cap, players, scope).also { it.setEnabled(enabled) } }
    DisposableEffect(players) { onDispose { TeardownTrace.section("chat.gifPlayers.close", players::close) } }
    // Once composed, so a composition left unused hands no GIFs out.
    SideEffect { chatGifs.gifs = gifs }
    // Apart, as only the window's focus takes the turns of held GIFs at once.
    val window = LocalWindowInfo.current
    val paused = LocalAnimationsPaused.current
    val playback = LocalSurfacePlayback.current
    LaunchedEffect(gifs, window) { snapshotFlow { window.isWindowFocused }.collect(gifs::setFocused) }
    LaunchedEffect(gifs, paused) { snapshotFlow { paused() }.collect(gifs::setPaused) }
    LaunchedEffect(gifs, playback) { snapshotFlow { playback() }.collect(gifs::setPlayback) }
    LaunchedEffect(gifs, listState) { snapshotFlow { !listState.isScrollInProgress }.collect(gifs::setSettled) }
    LaunchedEffect(gifs, enabled) { gifs.setEnabled(enabled) }
}
