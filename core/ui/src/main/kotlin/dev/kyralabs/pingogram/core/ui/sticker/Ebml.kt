package dev.kyralabs.pingogram.core.ui.sticker

/**
 * The EBML elements of a Matroska file ([bytes]), as [WebmReader] walks them: element IDs and sizes as variable-length
 * integers, sizes that may be unknown, and unsigned integers. Every read is bounds-checked: a damaged file throws
 * [Malformed] instead of reading past its end.
 */
internal class Ebml(
    private val bytes: ByteArray,
) {
    /** A file that is not what [WebmReader] reads. */
    class Malformed : Exception()

    val size: Int get() = bytes.size

    /** Calls [visit] with the ID and data range of each element from [start] to [end]. */
    fun elements(
        start: Int,
        end: Int,
        visit: (id: Long, from: Int, to: Int) -> Unit,
    ) {
        var position = start
        while (position < end) {
            val (id, idLength) = vint(position, keepMarker = true)
            val (size, sizeLength) = vint(position + idLength, keepMarker = false)
            val from = position + idLength + sizeLength
            val to = if (size == UNKNOWN_SIZE[sizeLength]) unknownEnd(id, from, end) else from + size
            if (to > end || to < from) throw Malformed()
            visit(id, from, to.toInt())
            position = to.toInt()
        }
    }

    /** The variable-length integer at [position] and how many bytes it takes; IDs keep their length marker. */
    fun vint(
        position: Int,
        keepMarker: Boolean,
    ): Pair<Long, Int> {
        val first = byteAt(position)
        val length = Integer.numberOfLeadingZeros(first) - (Int.SIZE_BITS - BITS_PER_BYTE) + 1
        if (length > Long.SIZE_BYTES || position + length > bytes.size) throw Malformed()
        var value = (if (keepMarker) first else first and (FULL_BYTE shr length)).toLong()
        for (index in 1 until length) value = (value shl BITS_PER_BYTE) or byteAt(position + index).toLong()
        return value to length
    }

    /** The unsigned integer from [start] to [end]. */
    fun uint(
        start: Int,
        end: Int,
    ): Long {
        if (end - start > Long.SIZE_BYTES) throw Malformed()
        var value = 0L
        for (index in start until end) value = (value shl BITS_PER_BYTE) or byteAt(index).toLong()
        return value
    }

    /** The ASCII text from [start] to [end], without trailing NULs. */
    fun text(
        start: Int,
        end: Int,
    ): String = String(bytes, start, end - start, Charsets.US_ASCII).trimEnd('\u0000')

    /** The bytes from [start] to [end], copied. */
    fun copy(
        start: Int,
        end: Int,
    ): ByteArray = bytes.copyOfRange(start, end)

    /** The byte at [index], unsigned. */
    fun byteAt(index: Int): Int {
        if (index !in bytes.indices) throw Malformed()
        return bytes[index].toInt() and FULL_BYTE
    }

    /** Where an element of unknown size ends: a Cluster where the next top-level element is, anything else at [end]. */
    private fun unknownEnd(
        id: Long,
        from: Int,
        end: Int,
    ): Long {
        if (id != CLUSTER) return end.toLong()
        var position = from
        while (position < end) {
            val (child, idLength) = vint(position, keepMarker = true)
            if (child in TOP_LEVEL) break
            val (size, sizeLength) = vint(position + idLength, keepMarker = false)
            if (size > end - position) throw Malformed()
            position += idLength + sizeLength + size.toInt()
        }
        return minOf(position, end).toLong()
    }

    companion object {
        const val CLUSTER = 0x1F43B675L
        const val BITS_PER_BYTE = 8
        private const val FULL_BYTE = 0xFF

        /** A variable-length integer keeps 7 bits of value in each byte. */
        private const val VALUE_BITS_PER_BYTE = 7

        /** The elements that end a Cluster of unknown size: those that sit beside Clusters in a Segment. */
        private val TOP_LEVEL =
            setOf(CLUSTER, 0x1C53BB6BL, 0x1254C367L, 0x114D9B74L, 0x1043A770L, 0x1941A469L, 0x1549A966L, 0x1654AE6BL)

        /** A size whose value bits are all ones, by its length in bytes: the size is unknown. */
        private val UNKNOWN_SIZE =
            LongArray(Long.SIZE_BYTES + 1) { length -> (1L shl (length * VALUE_BITS_PER_BYTE)) - 1 }
    }
}
