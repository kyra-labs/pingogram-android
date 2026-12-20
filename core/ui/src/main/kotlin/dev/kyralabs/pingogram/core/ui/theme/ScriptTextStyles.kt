package dev.kyralabs.pingogram.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import dev.kyralabs.pingogram.core.domain.model.Contrast

/** One style with each [Tracking], such as the message text ([ChatStyle.messageTextFor]). */
@Immutable
class ScriptTextStyles(
    val googleSansFlex: TextStyle,
    val material: TextStyle,
) {
    /** The style with [tracking]. */
    fun of(tracking: Tracking): TextStyle = if (tracking == Tracking.Material) material else googleSansFlex

    /** The style with [tracking] ([trackingOf]), or [fallback] for text without a tracking of its own. */
    fun of(
        tracking: Tracking?,
        fallback: TextStyle,
    ): TextStyle = tracking?.let(::of) ?: fallback

    override fun equals(other: Any?): Boolean =
        other is ScriptTextStyles && other.googleSansFlex == googleSansFlex && other.material == material

    override fun hashCode(): Int = googleSansFlex.hashCode() * HASH_MULTIPLIER + material.hashCode()

    private companion object {
        const val HASH_MULTIPLIER = 31
    }
}

/** [pingogramMessageText] with each [Tracking]. */
internal fun messageTextByScript(
    scale: Float,
    fontWeightAdjustment: Int,
    contrast: Contrast,
) = ScriptTextStyles(
    googleSansFlex = pingogramMessageText(scale, fontWeightAdjustment, contrast),
    material = pingogramMessageText(scale, fontWeightAdjustment, contrast, Tracking.Material),
)
