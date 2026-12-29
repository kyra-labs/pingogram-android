package dev.kyralabs.pingogram.feature.profile.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.kyralabs.pingogram.core.domain.model.Photo
import dev.kyralabs.pingogram.core.ui.theme.isDarkTheme
import dev.kyralabs.pingogram.core.ui.theme.pingogramColors
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlight
import dev.kyralabs.pingogram.core.ui.transition.ShownPicture
import dev.kyralabs.pingogram.core.ui.transition.mediaOriginOverlay
import dev.kyralabs.pingogram.core.ui.transition.mediaOriginPicture

/**
 * What a header's picture gets as [pull] makes it as wide as the page (`docs/DESIGN_SYSTEM.md` §6 "Profile header"):
 * the size of [photo] that is sharp there, over the smaller ones, or file [bigFileId] while the photo isn't known; and
 * a scrim at the top for the status bar and the bar's buttons, with light icons in the status bar. In a pane beside
 * another, whose status bar they share, the icons stay, and the scrim has the page's color.
 */
@Composable
internal fun BoxScope.WidePicture(
    photo: Photo?,
    bigFileId: Int,
    pull: HeaderPicturePull,
) {
    val room = pull.room
    val fade = remember { Animatable(0f) }
    val shown = remember { ShownPicture() }
    // First among the pictures, so a flight takes this one, but over them.
    MovingImage(
        fileId = photo?.fileIdFor(room.width) ?: bigFileId,
        sizePx = room.width,
        fade = fade,
        modifier =
            Modifier
                .matchParentSize()
                .zIndex(1f)
                .mediaOriginPicture(picture = shown)
                .graphicsLayer { alpha = fade.value * (pull.progress / SHARP_AT).coerceIn(0f, 1f) },
        shown = shown,
    )
    // The window's own width, as a pane passes itself off as the window (`PaneAsWindow`).
    val isWindowWide = room.width == LocalView.current.rootView.width
    val overlay = MaterialTheme.pingogramColors.mediaOverlay
    val scrim = if (isWindowWide) overlay else profilePageColor().copy(alpha = overlay.alpha)
    val height = room.top.toFloat()
    val brush = remember(scrim, height) { Brush.verticalGradient(listOf(scrim, Color.Transparent), endY = height) }
    Spacer(
        Modifier
            .matchParentSize()
            .zIndex(1f)
            .mediaOriginOverlay()
            .drawBehind {
                // Where the bar's top row is on the page, as far as the picture reaches under it.
                translate(top = -height * (1f - pull.progress.coerceAtMost(1f))) {
                    drawRect(brush, size = Size(room.width.toFloat(), height), alpha = topAlpha(pull.progress))
                }
            },
    )
    if (isWindowWide) LightStatusIcons(pull)
}

/**
 * Light icons in the status bar while [pull] is past half its way and the page is in front, else the theme's. They are
 * back before a screen that opens over the page sets its own, and light again once a viewer over it has gone: not as
 * its flight's scrim goes, which uncovers the page while the viewer is still there, but when its photo has landed, as
 * the viewer then puts back the icons it found. Changed only where they differ, as each change is a window relayout.
 */
@Composable
private fun LightStatusIcons(pull: HeaderPicturePull) {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    val isCovered = LocalAnimationsPaused.current
    val flight = LocalMediaFlight.current
    val isWide by remember(pull, isCovered, flight) {
        derivedStateOf { pull.progress > HALF && !isCovered() && flight?.away == null }
    }
    val isDark by rememberUpdatedState(isDarkTheme())
    if (!isWide) return
    LifecycleResumeEffect(window, isDark) {
        val bars = WindowCompat.getInsetsController(window, view)
        if (bars.isAppearanceLightStatusBars) bars.isAppearanceLightStatusBars = false
        var isOurs = true
        onPauseOrDispose {
            // Once: by the time a paused page goes, the icons are the next screen's.
            if (isOurs && !isDark && !bars.isAppearanceLightStatusBars) bars.isAppearanceLightStatusBars = true
            isOurs = false
        }
    }
}

/** How far the scrim at the top has come in: from half the way on, as the picture reaches the status bar. */
private fun topAlpha(progress: Float): Float = ((progress - HALF) / (1f - HALF)).coerceIn(0f, 1f)

/** How far the picture is pulled when its sharp size covers the smaller ones. */
private const val SHARP_AT = 0.2f

/** How far the picture is pulled when it gets its scrim and the status bar's icons change. */
private const val HALF = 0.5f
