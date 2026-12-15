package dev.kyralabs.pingogram.core.ui.sticker

/**
 * Reads a WebM video sticker's frames ([WebmVideo]) from its file's bytes, with the alpha stream that Matroska carries
 * beside each frame in its BlockAdditions (BlockAddID 1), which the platform's `MediaExtractor` leaves out
 * (`docs/adr/0048-animated-content-plays-in-the-chat.md`). Only what stickers use: the first VP9 video track, frames
 * without lacing. Anything else, or a damaged file, reads as null.
 */
internal object WebmReader {
    fun read(bytes: ByteArray): WebmVideo? =
        try {
            Parser(Ebml(bytes)).video()
        } catch (_: Ebml.Malformed) {
            null
        }

    private class Parser(
        private val ebml: Ebml,
    ) {
        private var timecodeScaleNs = DEFAULT_TIMECODE_SCALE_NS
        private var track = 0L
        private var width = 0
        private var height = 0
        private var frameDurationNs: Long? = null
        private var clusterTimecode = 0L
        private val frames = mutableListOf<WebmVideo.Frame>()

        fun video(): WebmVideo? {
            ebml.elements(0, ebml.size) { id, start, end -> if (id == SEGMENT) segment(start, end) }
            return if (track == 0L || frames.isEmpty() || minOf(width, height) <= 0) {
                null
            } else {
                WebmVideo(width, height, frameDurationNs?.let { it / NANOS_PER_MICRO }, frames.toList())
            }
        }

        private fun segment(
            start: Int,
            end: Int,
        ) = ebml.elements(start, end) { id, from, to ->
            when (id) {
                INFO -> info(from, to)
                TRACKS -> tracks(from, to)
                CLUSTER -> cluster(from, to)
            }
        }

        private fun info(
            start: Int,
            end: Int,
        ) = ebml.elements(start, end) { id, from, to ->
            when (id) {
                TIMECODE_SCALE -> timecodeScaleNs = ebml.uint(from, to)
            }
        }

        /** The TrackEntries up to the first VP9 one, which is the track read. */
        private fun tracks(
            start: Int,
            end: Int,
        ) = ebml.elements(start, end) { id, from, to ->
            when {
                id == TRACK_ENTRY && track == 0L -> trackEntry(from, to)
            }
        }

        private fun trackEntry(
            start: Int,
            end: Int,
        ) {
            var number = 0L
            var codec = ""
            var pixels = 0 to 0
            var duration: Long? = null
            ebml.elements(start, end) { id, from, to ->
                when (id) {
                    TRACK_NUMBER -> number = ebml.uint(from, to)
                    CODEC_ID -> codec = ebml.text(from, to)
                    DEFAULT_DURATION -> duration = ebml.uint(from, to)
                    VIDEO -> pixels = videoSize(from, to)
                }
            }
            if (codec == VP9 && number > 0) {
                track = number
                width = pixels.first
                height = pixels.second
                frameDurationNs = duration
            }
        }

        private fun videoSize(
            start: Int,
            end: Int,
        ): Pair<Int, Int> {
            var size = 0 to 0
            ebml.elements(start, end) { id, from, to ->
                when (id) {
                    PIXEL_WIDTH -> size = ebml.uint(from, to).toInt() to size.second
                    PIXEL_HEIGHT -> size = size.first to ebml.uint(from, to).toInt()
                }
            }
            return size
        }

        private fun cluster(
            start: Int,
            end: Int,
        ) = ebml.elements(start, end) { id, from, to ->
            when (id) {
                TIMECODE -> clusterTimecode = ebml.uint(from, to)
                SIMPLE_BLOCK -> block(from, to, keyframe = null, alpha = null)
                BLOCK_GROUP -> group(from, to)
            }
        }

        /** A BlockGroup: its Block, keyed unless it refers to another frame, with the alpha of its BlockAdditions. */
        private fun group(
            start: Int,
            end: Int,
        ) {
            var block: IntRange? = null
            var referenced = false
            var alpha: ByteArray? = null
            ebml.elements(start, end) { id, from, to ->
                when (id) {
                    BLOCK -> block = from until to
                    REFERENCE_BLOCK -> referenced = true
                    BLOCK_ADDITIONS -> alpha = alpha ?: additions(from, to)
                }
            }
            block?.let { block(it.first, it.last + 1, keyframe = !referenced, alpha = alpha) }
        }

        /** The alpha channel among BlockAdditions: the BlockMore whose BlockAddID is 1. */
        private fun additions(
            start: Int,
            end: Int,
        ): ByteArray? {
            var alpha: ByteArray? = null
            ebml.elements(start, end) { id, from, to ->
                if (id == BLOCK_MORE) {
                    var addId = 1L
                    var additional: ByteArray? = null
                    ebml.elements(from, to) { child, a, b ->
                        when (child) {
                            BLOCK_ADD_ID -> addId = ebml.uint(a, b)
                            BLOCK_ADDITIONAL -> additional = ebml.copy(a, b)
                        }
                    }
                    if (addId == ALPHA_ADD_ID) alpha = additional
                }
            }
            return alpha
        }

        /**
         * A Block or SimpleBlock of the video track: its header, then the frame. [keyframe] is null for a SimpleBlock,
         * whose flags say it.
         */
        private fun block(
            start: Int,
            end: Int,
            keyframe: Boolean?,
            alpha: ByteArray?,
        ) {
            val (number, length) = ebml.vint(start, keepMarker = false)
            val header = start + length + BLOCK_HEADER_BYTES
            if (header > end) throw Ebml.Malformed()
            if (number != track) return
            val timecode = start + length
            val relative = ((ebml.byteAt(timecode) shl Ebml.BITS_PER_BYTE) or ebml.byteAt(timecode + 1)).toShort()
            val flags = ebml.byteAt(header - 1)
            if (flags and LACING != 0) throw Ebml.Malformed()
            frames +=
                WebmVideo.Frame(
                    timeUs = (clusterTimecode + relative) * timecodeScaleNs / NANOS_PER_MICRO,
                    keyframe = keyframe ?: (flags and KEYFRAME != 0),
                    data = ebml.copy(header, end),
                    alpha = alpha,
                )
        }
    }

    private const val SEGMENT = 0x18538067L
    private const val INFO = 0x1549A966L
    private const val TIMECODE_SCALE = 0x2AD7B1L
    private const val TRACKS = 0x1654AE6BL
    private const val TRACK_ENTRY = 0xAEL
    private const val TRACK_NUMBER = 0xD7L
    private const val CODEC_ID = 0x86L
    private const val DEFAULT_DURATION = 0x23E383L
    private const val VIDEO = 0xE0L
    private const val PIXEL_WIDTH = 0xB0L
    private const val PIXEL_HEIGHT = 0xBAL
    private const val CLUSTER = Ebml.CLUSTER
    private const val TIMECODE = 0xE7L
    private const val SIMPLE_BLOCK = 0xA3L
    private const val BLOCK_GROUP = 0xA0L
    private const val BLOCK = 0xA1L
    private const val REFERENCE_BLOCK = 0xFBL
    private const val BLOCK_ADDITIONS = 0x75A1L
    private const val BLOCK_MORE = 0xA6L
    private const val BLOCK_ADD_ID = 0xEEL
    private const val BLOCK_ADDITIONAL = 0xA5L
    private const val ALPHA_ADD_ID = 1L
    private const val VP9 = "V_VP9"
    private const val DEFAULT_TIMECODE_SCALE_NS = 1_000_000L
    private const val NANOS_PER_MICRO = 1_000L

    /** A Block's header after its track number: a 16-bit relative timecode and a byte of flags. */
    private const val BLOCK_HEADER_BYTES = 3
    private const val KEYFRAME = 0x80
    private const val LACING = 0x06
}
