package dev.kyralabs.pingogram.feature.chat.ui.gif

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The hardware decoder GIFs play on, looked up with [find] once and kept: the device's ([Device]) once per process,
 * not once per conversation. Asking the platform's codec list takes milliseconds, so the first lookup runs off the
 * main thread; the ones after it return at once.
 */
internal class GifDecoderLookup(
    find: () -> HardwareDecoder?,
) {
    private val found = lazy(LazyThreadSafetyMode.SYNCHRONIZED, find)

    /** The decoder, or null without one: found on [dispatcher] the first time, kept from then on. */
    suspend fun decoder(dispatcher: CoroutineDispatcher = Dispatchers.Default): HardwareDecoder? =
        if (found.isInitialized()) found.value else withContext(dispatcher) { found.value }

    companion object {
        /** The device's hardware H.264 decoder ([InlineGifCap.hardwareDecoder]), for the whole process. */
        val Device = GifDecoderLookup(InlineGifCap::hardwareDecoder)
    }
}
