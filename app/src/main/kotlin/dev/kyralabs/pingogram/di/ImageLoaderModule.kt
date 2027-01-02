package dev.kyralabs.pingogram.di

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.WindowManager
import coil3.ImageLoader
import coil3.memory.MemoryCache
import coil3.request.allowHardware
import coil3.serviceLoaderEnabled
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.ui.image.TdlibFileFetcher
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImage
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImageKeyer
import dev.kyralabs.pingogram.core.ui.memory.trimWhenUiHidden
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import javax.inject.Singleton

/**
 * The app's Coil [ImageLoader] (`docs/PERFORMANCE.md` §4), which `PingogramApplication` hands to Coil the first time an
 * image is shown, so nothing is built at start-up.
 */
@Module
@InstallIn(SingletonComponent::class)
object ImageLoaderModule {
    @Provides
    @Singleton
    fun imageLoader(
        @ApplicationContext context: Context,
        shown: ShownAccount,
        @ApplicationScope scope: CoroutineScope,
    ): ImageLoader =
        tdlibImageLoader(context, shown.fileFetcher()).also { imageLoader ->
            imageLoader.clearMemoryCacheOn(shown.staleFiles(), scope)
            context.trimWhenUiHidden(imageLoader::trimMemoryCache)
        }
}

/**
 * Fetches an image from the account it names, and one that names none from the account the screens show as it starts,
 * the demo's while the demo is on; that one fails if another account shows once its file is there.
 */
internal fun ShownAccount.fileFetcher(): TdlibFileFetcher.Factory =
    TdlibFileFetcher.Factory(filesOf = { slot -> files(slot) }, activeSlot = { slot })

/**
 * Loads [TdlibFileImage]s from TDLib's files ([TdlibFileFetcher]) and keeps decoded images in memory only:
 *
 * - a memory cache of two full-screen pictures ([memoryCacheBytes]), keyed by file id and, for another account's
 *   images, its slot ([TdlibFileImageKeyer]); the shown account's are dropped on a switch and as the demo turns on or
 *   off ([clearMemoryCacheOn]),
 *   and once the app's screens are out of sight it keeps its most recently used quarter ([trimMemoryCache]); Coil
 *   empties it itself when the app goes to the background;
 * - no disk cache: TDLib keeps the files, and a second copy would only take storage;
 * - hardware bitmaps, which keep pixels in graphics memory, out of the app's heap;
 * - no network: Coil has no network fetcher (no `coil-network-*` artifact, `gradle/libs.versions.toml`), and
 *   components that libraries register through Java's service loader are ignored, so none can add one
 *   (`REQUIREMENTS.md` §6.2). Coil's own decoders and its fetchers for local data stay.
 */
internal fun tdlibImageLoader(
    context: Context,
    fetcher: TdlibFileFetcher.Factory,
): ImageLoader =
    ImageLoader
        .Builder(context)
        .components {
            add(TdlibFileImageKeyer())
            add(fetcher)
        }.memoryCache { MemoryCache.Builder().maxSizeBytes(context.memoryCacheBytes()).build() }
        .diskCache(null)
        .allowHardware(true)
        .serviceLoaderEnabled(false)
        .build()

/** Empties the memory cache each time [stale] emits: the shown account's file ids now name other files. */
internal fun ImageLoader.clearMemoryCacheOn(
    stale: Flow<Unit>,
    scope: CoroutineScope,
) {
    scope.launch { stale.collect { memoryCache?.clear() } }
}

/**
 * Keeps the most recently used quarter of the memory cache: the images of the screen last shown show at once when the
 * app comes back, and the rest are decoded again from TDLib's files when they show.
 */
internal fun ImageLoader.trimMemoryCache() {
    memoryCache?.let { cache -> cache.trimToSize(cache.maxSize / KEPT_WHEN_TRIMMED) }
}

/**
 * The memory cache's limit: two full-screen pictures at 4 bytes a pixel, what one screen of the chat list and one open
 * conversation show at once (a photo wallpaper a screen in size, a screen of media under it, the list's avatars), and
 * never more than a quarter of the app's memory class, the limit before. The arithmetic for two phones is in
 * `docs/PERFORMANCE.md` §4.
 */
internal fun memoryCacheBytes(
    screenWidthPx: Int,
    screenHeightPx: Int,
    memoryClassMb: Int,
): Long {
    val screens = SCREENS_KEPT * BYTES_PER_PIXEL * screenWidthPx.toLong() * screenHeightPx
    val memoryClassShare = memoryClassMb.toLong() * BYTES_PER_MB / MEMORY_CLASS_SHARE
    return minOf(screens, memoryClassShare).coerceAtLeast(1)
}

/**
 * [memoryCacheBytes] for the largest window the app can have and this device's memory class. The cache is sized once,
 * while multi-window, rotation and folding change the window after: the largest bounds hold for all of them.
 */
private fun Context.memoryCacheBytes(): Long {
    val (width, height) = largestWindowPx()
    val memoryClass = getSystemService(ActivityManager::class.java).memoryClass
    return memoryCacheBytes(width, height, memoryClass)
}

/**
 * The largest bounds the app's window can have, in pixels: its maximum window metrics, or before Android 11 the
 * default display's resolution.
 */
internal fun Context.largestWindowPx(): Pair<Int, Int> {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val bounds = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        return bounds.width() to bounds.height()
    }
    val mode = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).mode
    return mode.physicalWidth to mode.physicalHeight
}

private const val SCREENS_KEPT = 2
private const val BYTES_PER_PIXEL = 4
private const val BYTES_PER_MB = 1024L * 1024

/** The memory cache never takes more than a quarter of the memory class. */
private const val MEMORY_CLASS_SHARE = 4

/** [trimMemoryCache] keeps a quarter of the memory cache's limit. */
private const val KEPT_WHEN_TRIMMED = 4
