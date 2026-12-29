package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Immutable

/** How many pixels are cut off an element's [top] and [bottom]. */
@Immutable
internal data class VerticalCut(
    val top: Int,
    val bottom: Int,
) {
    companion object {
        val None = VerticalCut(0, 0)
    }
}
