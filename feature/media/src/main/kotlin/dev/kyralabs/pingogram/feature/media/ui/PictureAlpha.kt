package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import coil3.BitmapImage
import coil3.Image
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext

/** Whether a page's picture can have transparent parts: known once a copy of it is decoded, false until then. */
@Stable
internal class PictureAlpha {
    var hasAlpha by mutableStateOf(false)
        private set

    /** [image] is what the page shows of the picture. */
    fun shows(image: Image?) {
        hasAlpha = (image as? BitmapImage)?.bitmap?.hasAlpha() == true
    }
}

/** The [PictureAlpha] of TDLib file [fileId]'s picture, known at once where a copy of it is in memory. */
@Composable
internal fun rememberPictureAlpha(fileId: Int): PictureAlpha {
    val context = LocalPlatformContext.current
    val cached = cachedImageKey(fileId)
    return remember(fileId) {
        PictureAlpha().apply {
            if (cached != null) {
                shows(
                    SingletonImageLoader
                        .get(context)
                        .memoryCache
                        ?.get(cached)
                        ?.image,
                )
            }
        }
    }
}
