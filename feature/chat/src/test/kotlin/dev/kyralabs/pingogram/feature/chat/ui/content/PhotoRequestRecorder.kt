package dev.kyralabs.pingogram.feature.chat.ui.content

import android.content.Context
import android.graphics.Bitmap
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.allowHardware
import coil3.serviceLoaderEnabled
import coil3.size.Dimension
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImage
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImageKeyer
import kotlinx.coroutines.Dispatchers
import kotlin.coroutines.EmptyCoroutineContext

/** Records every [TdlibFileImage] Coil is asked for. Without a memory cache, so that each request is recorded. */
internal class PhotoRequestRecorder {
    /** One image asked of TDLib: the file, and the pixels it is to be decoded at (null where Coil was given none). */
    data class AskedImage(
        val fileId: Int,
        val width: Int?,
        val height: Int?,
    )

    val requests = mutableListOf<AskedImage>()

    @OptIn(DelicateCoilApi::class)
    fun install(context: Context) {
        val picture = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
        val fetcher = Fetcher { ImageFetchResult(picture.asImage(), isSampled = false, DataSource.DISK) }
        SingletonImageLoader.setUnsafe(
            ImageLoader
                .Builder(context)
                .components {
                    add(TdlibFileImageKeyer())
                    add(
                        Fetcher.Factory<TdlibFileImage> { data, options, _ ->
                            val width = (options.size.width as? Dimension.Pixels)?.px
                            val height = (options.size.height as? Dimension.Pixels)?.px
                            requests += AskedImage(data.fileId, width, height)
                            fetcher
                        },
                    )
                }.memoryCache { null }
                .allowHardware(false)
                // Loads run where the caller is, on the main looper the compose rule idles.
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
