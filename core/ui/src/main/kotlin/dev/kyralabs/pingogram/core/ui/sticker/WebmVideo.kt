package dev.kyralabs.pingogram.core.ui.sticker

/**
 * The VP9 frames of a WebM video sticker, as [WebmReader] reads them: [width] × [height] pixels, one frame every
 * [frameDurationUs] microseconds when the file says so, and [frames] in file order
 * (`docs/adr/0048-animated-content-plays-in-the-chat.md`).
 */
internal class WebmVideo(
    val width: Int,
    val height: Int,
    val frameDurationUs: Long?,
    val frames: List<Frame>,
) {
    /** Whether any frame carries an alpha stream: the sticker has transparent parts. */
    val hasAlpha: Boolean get() = frames.any { it.alpha != null }

    /**
     * One frame: its VP9 [data], shown at [timeUs] from the start; a [keyframe] decodes without the frames before it.
     * [alpha] is the frame's alpha channel as a VP9 frame of its own, whose luma is the alpha; null where it has none.
     */
    class Frame(
        val timeUs: Long,
        val keyframe: Boolean,
        val data: ByteArray,
        val alpha: ByteArray?,
    )
}
