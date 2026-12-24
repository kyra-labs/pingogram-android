package dev.kyralabs.pingogram.core.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import dev.kyralabs.pingogram.core.domain.model.Contrast
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * [content] in the colors of a chat's wallpaper (`docs/adr/0041-chat-colors-from-the-wallpaper.md`): the
 * [contentColorScheme] of [seed] in the enclosing [PingogramTheme]'s light or dark, contrast level and AMOLED black,
 * with the bubbles' and the conversation's colors ([PingogramColors]) made from it. A null [seed] (no wallpaper, or one
 * whose seed is not known yet) keeps the enclosing colors exactly. The scheme is computed once per seed and look, on
 * [dispatcher], and kept; meanwhile the enclosing colors show. One that arrives while the conversation opens (the
 * first [OPENING_MILLIS], as a seed kept on the device loads) shows at once; a change after that cross-fades as a
 * theme change does. The typography, shapes, category colors and chat style stay the enclosing theme's. With
 * [awaitsSeed] false (no wallpaper, or one without a seed) and no [seed], nothing runs or recomposes for the opening.
 */
@Composable
fun WallpaperColorsTheme(
    seed: Int?,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    awaitsSeed: Boolean = true,
    content: @Composable () -> Unit,
) {
    val settings = LocalThemeSettings.current
    val contrast = systemContrastOrNull() ?: settings.contrast
    val key = seed?.let { WallpaperSchemeKey(it, settings.dark, contrast, settings.amoledBlack) }
    val target by produceState(WallpaperSchemes.cached(key), key) {
        value = key?.let { withContext(dispatcher) { WallpaperSchemes.get(it) } }
    }
    val enclosing = MaterialTheme.colorScheme
    val enclosingColors = LocalPingogramColors.current
    // A crossfade gives every frame a new scheme, recomposing all that reads colors: while the conversation opens,
    // the first scheme (after a cold start, made as the stored seed loads) snaps in instead of fading over its first
    // frames (docs/PERFORMANCE.md §4). Read only as a scheme arrives, so the opening's end recomposes nothing.
    val expectsScheme = seed != null || awaitsSeed
    val opening = remember { mutableStateOf(expectsScheme) }
    if (expectsScheme) {
        LaunchedEffect(Unit) {
            delay(OPENING_MILLIS)
            opening.value = false
        }
    }
    // Without a scheme the enclosing one shows as it is, cross-fading with the app's theme; the transition still
    // follows it, so a scheme that arrives once the conversation is open fades in from the colors on screen.
    val transition =
        animateColorScheme(target ?: enclosing, ExpressiveMotionScheme.defaultEffectsSpec(), snap = { opening.value })
    val colorScheme = if (target == null) enclosing else transition
    val colors =
        remember(colorScheme, enclosingColors, settings.dark, settings.amoledBlack) {
            if (colorScheme === enclosing) {
                enclosingColors
            } else {
                pingogramColors(colorScheme, settings.dark, enclosingColors.categories, settings.amoledBlack)
            }
        }
    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = ExpressiveMotionScheme,
        shapes = MaterialTheme.shapes,
        typography = MaterialTheme.typography,
    ) {
        CompositionLocalProvider(LocalPingogramColors provides colors, content = content)
    }
}

/** A wallpaper scheme's seed and look: what [WallpaperSchemes] keeps one scheme for. */
internal data class WallpaperSchemeKey(
    val seed: Int,
    val dark: Boolean,
    val contrast: Contrast,
    val amoledBlack: Boolean,
)

/**
 * The wallpaper schemes made so far, the most recently used few kept: opening a chat again, or another with the same
 * wallpaper, needs no new scheme.
 */
internal object WallpaperSchemes {
    private const val KEPT = 8

    private val schemes =
        object : LinkedHashMap<WallpaperSchemeKey, ColorScheme>(KEPT, LOAD_FACTOR, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<WallpaperSchemeKey, ColorScheme>?): Boolean =
                size > KEPT
        }

    /** The scheme of [key] if it was made already; null for a null key or one not made yet. */
    fun cached(key: WallpaperSchemeKey?): ColorScheme? = key?.let { synchronized(schemes) { schemes[it] } }

    /** The scheme of [key], made now if it was not yet: a few milliseconds, so off the main thread. */
    fun get(key: WallpaperSchemeKey): ColorScheme =
        cached(key) ?: make(key).also { synchronized(schemes) { schemes[key] = it } }

    private fun make(key: WallpaperSchemeKey): ColorScheme {
        val scheme = contentColorScheme(Color(key.seed), key.dark, key.contrast)
        return if (key.amoledBlack) scheme.withAmoledSurfaces() else scheme
    }

    private const val LOAD_FACTOR = 0.75f
}

/**
 * How long a conversation counts as opening for [WallpaperColorsTheme]: about its pane's slide in, on the default
 * spatial spring.
 */
internal const val OPENING_MILLIS = 500L
