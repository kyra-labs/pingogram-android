package dev.kyralabs.pingogram.feature.media.photoeditor

/**
 * The crop frame's ratios (`docs/adr/0054-photo-editor.md` §5), one chosen at a time: [Free] keeps none, [Original]
 * the photo's own, the others [long] : [short], wide unless "Portrait" swaps them ([portraitSwaps]).
 */
enum class CropRatio(
    val long: Int,
    val short: Int,
) {
    Free(long = 0, short = 0),
    Original(long = 0, short = 0),
    Square(long = 1, short = 1),
    ThreeTwo(long = 3, short = 2),
    FourThree(long = 4, short = 3),
    SixteenNine(long = 16, short = 9),
    ;

    /** Whether "Portrait" changes this ratio: the fixed ones that are not square. */
    val portraitSwaps: Boolean get() = long != short

    /**
     * The frame's width over its height on a photo [photoAspect] times wider than tall, as shown; null for [Free],
     * which keeps none.
     */
    internal fun aspect(
        photoAspect: Float,
        portrait: Boolean,
    ): Float? =
        when (this) {
            Free -> null
            Original -> photoAspect
            else -> if (portrait) short.toFloat() / long else long.toFloat() / short
        }
}
