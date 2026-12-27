package dev.kyralabs.pingogram.feature.media.ui.region

/** What limits the squares in view: [bytes] of memory, at [bytesPerPixel] for each decoded pixel. */
internal data class RegionBudget(
    val bytes: Long,
    val bytesPerPixel: Int,
)
