package dev.kyralabs.pingogram.feature.chat.ui.privacy

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.allowHardware
import coil3.serviceLoaderEnabled
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImage
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImageKeyer
import kotlinx.coroutines.Dispatchers
import kotlin.coroutines.EmptyCoroutineContext

/** Stands in for Coil's loader and records the TDLib file of every picture asked for, loading a blank one. */
internal class PrivacyImageRequests(
    private val color: Int = Color.TRANSPARENT,
) {
    private val requested = mutableListOf<Int>()

    /** The files asked for so far, each once, in the order asked. */
    val fileIds: List<Int> get() = requested.distinct()

    @OptIn(DelicateCoilApi::class)
    fun install(context: Context) {
        val picture = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
        picture.eraseColor(color)
        val fetcher = Fetcher { ImageFetchResult(picture.asImage(), isSampled = false, DataSource.DISK) }
        SingletonImageLoader.setUnsafe(
            ImageLoader
                .Builder(context)
                .components {
                    add(TdlibFileImageKeyer())
                    add(
                        Fetcher.Factory<TdlibFileImage> { data, _, _ ->
                            requested += data.fileId
                            fetcher
                        },
                    )
                }.allowHardware(false)
                .memoryCache { null }
                // Everything on the main looper the compose rule idles, so a load ends inside waitForIdle.
                .coroutineContext(Dispatchers.Main.immediate)
                .interceptorCoroutineContext(EmptyCoroutineContext)
                .fetcherCoroutineContext(EmptyCoroutineContext)
                .decoderCoroutineContext(EmptyCoroutineContext)
                .serviceLoaderEnabled(false)
                .build(),
        )
    }

    @OptIn(DelicateCoilApi::class)
    fun uninstall() = SingletonImageLoader.reset()

    private companion object {
        const val SIDE = 8
    }
}
