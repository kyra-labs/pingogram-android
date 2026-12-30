package dev.kyralabs.pingogram.feature.media.ui

import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.feature.media.ui.region.FileRegionSource
import dev.kyralabs.pingogram.feature.media.ui.region.LOW_RAM_REGION_BUDGET
import dev.kyralabs.pingogram.feature.media.ui.region.REGION_BUDGET
import dev.kyralabs.pingogram.feature.media.ui.region.RegionBudget
import dev.kyralabs.pingogram.feature.media.ui.region.RegionTiles
import dev.kyralabs.pingogram.feature.media.ui.region.planRegions
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomBounds
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomState
import dev.kyralabs.pingogram.feature.media.ui.zoom.readPictureOrientation
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.ContinuationInterceptor

/**
 * The parts of a zoomed page's picture decoded from its file (`docs/PERFORMANCE.md` §4): its [tiles] once the file
 * is open, within [budget] bytes; [unavailable] for a file that can't be decoded in parts (a GIF, a BMP, a damaged
 * one), which keeps the picture decoded for the page. They go with the other picture caches when Android trims the
 * app's memory once its screens are out of sight.
 */
@Stable
internal class PageRegions(
    val zoom: ZoomState,
    val budget: Long,
    val config: Bitmap.Config,
) : ComponentCallbacks2 {
    var tiles: RegionTiles? by mutableStateOf(null)
    var unavailable by mutableStateOf(false)

    /** The pixels of the picture decoded for the page at rest, which the regions lie over. */
    var atRest by mutableStateOf(IntSize.Zero)

    override fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) tiles?.clear()
    }

    override fun onConfigurationChanged(newConfig: Configuration) = Unit

    @Deprecated("Android sends onTrimMemory instead; this one is no longer called on its own.")
    override fun onLowMemory() = Unit
}

/** How a page is zoomed: its [state], whether it [isZoomed] in, its [bounds] and the [regions] decoded for it. */
internal data class PageZoom(
    val state: ZoomState?,
    val isZoomed: Boolean,
    val bounds: ZoomBounds,
    val regions: PageRegions?,
)

/** Whether a [zoomed] page decodes its whole picture sharper, as before: nothing of it is decoded in parts. */
internal fun PageRegions?.sharpensWhole(zoomed: Boolean): Boolean = zoomed && this?.unavailable != false

/** Where a picture file's regions are read; one read at a time for a page. */
internal val LocalRegionReads = staticCompositionLocalOf<CoroutineDispatcher> { Dispatchers.IO }

/**
 * The regions of [media]'s picture while its page is zoomed in with [zoom], the picture is on the device and its
 * real size is known ([bounds]); null otherwise, so fitted again, turned away or closed, everything is let go, as it
 * is when the page's size changes. None over a live photo's [motion].
 */
@Composable
internal fun rememberPageRegions(
    media: ViewerMedia,
    files: ImmutableMap<Int, FileState>,
    zoom: ZoomState?,
    motion: PageSurface?,
    bounds: ZoomBounds,
): PageRegions? {
    val image = (media as? ViewerMedia.Image)?.takeIf { motion == null && bounds.pixels != IntSize.Zero }
    val path = image?.let { (files[it.fileId] as? FileState.Downloaded)?.path }
    val zoomed by remember(zoom) { derivedStateOf { zoom?.isZoomed == true } }
    val zoomedIn = zoom?.takeIf { zoomed }
    if (image == null || path == null || zoomedIn == null) return null
    return rememberOpenedRegions(image, path, zoomedIn, bounds)
}

@Composable
private fun rememberOpenedRegions(
    media: ViewerMedia.Image,
    path: String,
    zoom: ZoomState,
    bounds: ZoomBounds,
): PageRegions {
    val pixels = bounds.pixels
    val lowRam = LocalLowRamDevice.current
    val regions =
        // A page of another size (a rotation, a resized window) starts afresh: the squares of the old view go.
        remember(media.fileId, path, zoom, lowRam, bounds.container) {
            // On a low-RAM phone a region takes two bytes a pixel where the picture is opaque, within less memory.
            if (lowRam) {
                PageRegions(zoom, LOW_RAM_REGION_BUDGET, Bitmap.Config.RGB_565)
            } else {
                PageRegions(zoom, REGION_BUDGET, Bitmap.Config.ARGB_8888)
            }
        }
    val window = LocalWindowInfo.current.containerSize
    val full = media.full
    // A low-RAM phone's picture at rest is decoded no larger than the window (`LowRamFullSize`).
    val asked =
        if (lowRam) {
            viewerDecodeSize(full.width, full.height, window, headroom = 1)
        } else {
            viewerDecodeSize(full.width, full.height, window)
        }
    val atRest = IntSize(minOf(asked.width, pixels.width), minOf(asked.height, pixels.height))
    SideEffect { regions.atRest = atRest }
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val dispatcher = LocalRegionReads.current
    DisposableEffect(regions, dispatcher) {
        val reads = dispatcher.limitedParallelism(1)
        val main = requireNotNull(scope.coroutineContext[ContinuationInterceptor])
        var left = false
        scope.launch(reads) {
            val source = FileRegionSource.open(path, readPictureOrientation(path))
            // A file opened as the page left is closed here; nothing else would.
            withContext(NonCancellable + main) {
                when {
                    left -> source?.close()
                    source == null -> regions.unavailable = true
                    else -> regions.tiles = RegionTiles(source, scope, reads, regions.budget, regions.config)
                }
            }
        }
        context.registerComponentCallbacks(regions)
        onDispose {
            left = true
            context.unregisterComponentCallbacks(regions)
            regions.tiles?.close()
            regions.tiles = null
        }
    }
    return regions
}

/**
 * [regions]' squares over the picture in its fitted box, coarser ones under finer ones, so the picture decoded for
 * the page shows wherever none is ready. While the zoom moves, only what was asked for and is still in view is decoded;
 * two frames after it rests, what is in view is asked for, nearest the middle first. Over a [picture] with transparent
 * parts a square replaces what is below it, so a half transparent part is not drawn twice ([onChecks]).
 */
@Composable
internal fun BoxScope.RegionLayer(
    regions: PageRegions?,
    bounds: ZoomBounds,
    picture: PictureAlpha,
) {
    val tiles = regions?.tiles ?: return
    val zoom = regions.zoom
    // Squares let go while the app was out of sight are decoded again when it is back.
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(tiles) {
        resumes++
        onPauseOrDispose {}
    }
    LaunchedEffect(tiles, zoom, bounds, regions.atRest, resumes) {
        snapshotFlow { zoom.zoom to tiles.bytesPerPixel }.collectLatest { (current, perPixel) ->
            val budget = RegionBudget(regions.budget, perPixel)
            val plan = planRegions(tiles.picture, regions.atRest, bounds, current, budget)
            tiles.narrow(plan)
            repeat(SETTLED_FRAMES) { withFrameNanos {} }
            tiles.want(plan)
        }
    }
    Canvas(Modifier.matchParentSize()) {
        val pixels = tiles.picture
        val blend = if (picture.hasAlpha) BlendMode.Src else BlendMode.SrcOver
        scale(size.width / pixels.width, size.height / pixels.height, pivot = Offset.Zero) {
            tiles.shown.entries.sortedByDescending { it.key.sample }.forEach { (tile, image) ->
                val rect = tile.rect(pixels)
                drawImage(image, dstOffset = rect.topLeft, dstSize = rect.size, blendMode = blend)
            }
        }
    }
}

/** The frames a zoom stays unchanged before its view counts as resting: a finger that stopped, a spring that ended. */
private const val SETTLED_FRAMES = 2
