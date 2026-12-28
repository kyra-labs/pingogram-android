package dev.kyralabs.pingogram.feature.profile.ui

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
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.ProfilePhoto
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImage
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImageKeyer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import org.junit.rules.ExternalResource
import org.robolectric.RuntimeEnvironment
import kotlin.coroutines.EmptyCoroutineContext

/**
 * The files of a header's [photo] for tests, on the device or on their way ([small], [big]): Coil gets each as [draw]
 * paints it, at the side it asks for ([asked]) and never larger than the file (160 px and 640 px, as TDLib's). Any
 * other file is there with [big], at most 1280 px.
 */
class HeaderPictures(
    private val draw: (fileId: Int, side: Int) -> Bitmap,
) : ExternalResource() {
    val photo = ProfilePhoto(small = FileRef(SMALL, 0), big = FileRef(BIG, 0), minithumbnail = null)

    /** The small file: here once completed, refused if it completes with an error. */
    val small = CompletableDeferred<Unit>()

    /** The big file, as [small]. */
    val big = CompletableDeferred<Unit>()

    /** The sides Coil asked for, in pixels, by file id. */
    val asked = mutableMapOf<Int, Int?>()

    @OptIn(DelicateCoilApi::class)
    override fun before() =
        SingletonImageLoader.setUnsafe(
            ImageLoader
                .Builder(RuntimeEnvironment.getApplication())
                .components {
                    add(TdlibFileImageKeyer())
                    add(
                        Fetcher.Factory<TdlibFileImage> { data, options, _ ->
                            val side = (options.size.width as? Dimension.Pixels)?.px
                            asked[data.fileId] = side
                            Fetcher { fetch(data.fileId, side) }
                        },
                    )
                }.allowHardware(false)
                // Loads run where the caller is, on the main looper the compose rule idles.
                .coroutineContext(Dispatchers.Main.immediate)
                .interceptorCoroutineContext(EmptyCoroutineContext)
                .fetcherCoroutineContext(EmptyCoroutineContext)
                .decoderCoroutineContext(EmptyCoroutineContext)
                .serviceLoaderEnabled(false)
                .build(),
        )

    @OptIn(DelicateCoilApi::class)
    override fun after() = SingletonImageLoader.reset()

    /** From now on no file loads any more, and Coil's memory has none. */
    fun forget() {
        isGone = true
        SingletonImageLoader.get(RuntimeEnvironment.getApplication()).memoryCache?.clear()
    }

    private var isGone = false

    private suspend fun fetch(
        fileId: Int,
        side: Int?,
    ): ImageFetchResult {
        val (file, own) =
            when (fileId) {
                SMALL -> small to SMALL_SIDE
                BIG -> big to BIG_SIDE
                else -> big to LARGEST_SIDE
            }
        file.await()
        if (isGone) awaitCancellation()
        val picture = draw(fileId, minOf(own, side ?: own))
        return ImageFetchResult(picture.asImage(), isSampled = picture.width < own, DataSource.DISK)
    }

    companion object {
        const val SMALL = 1
        const val BIG = 2
        private const val SMALL_SIDE = 160
        private const val BIG_SIDE = 640
        private const val LARGEST_SIDE = 1280
    }
}
