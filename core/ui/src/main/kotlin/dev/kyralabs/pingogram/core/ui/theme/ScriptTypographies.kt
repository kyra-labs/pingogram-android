package dev.kyralabs.pingogram.core.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import dev.kyralabs.pingogram.core.domain.model.Contrast

/** The theme's typography with each [Tracking], for [typographyFor]: both cached by [pingogramTypography]. */
@Immutable
internal class ScriptTypographies(
    val googleSansFlex: Typography,
    val material: Typography,
) {
    fun of(tracking: Tracking): Typography = if (tracking == Tracking.Material) material else googleSansFlex
}

internal fun scriptTypographies(
    fontWeightAdjustment: Int,
    contrast: Contrast,
) = ScriptTypographies(
    googleSansFlex = pingogramTypography(fontWeightAdjustment, contrast, Tracking.GoogleSansFlex),
    material = pingogramTypography(fontWeightAdjustment, contrast, Tracking.Material),
)

internal val LocalScriptTypographies = staticCompositionLocalOf<ScriptTypographies?> { null }
