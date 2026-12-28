package dev.kyralabs.pingogram.feature.profile.ui

/**
 * The way of a header's picture from its place at rest to the page's width ([HeaderPicturePull]), in pixels: how far
 * its lower edge goes ([way], 0 where it stays), how wide it gets ([width]), and how far down it starts ([top]).
 */
internal data class HeaderPictureRoom(
    val way: Int = 0,
    val width: Int = 0,
    val top: Int = 0,
)
