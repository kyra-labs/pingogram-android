package dev.kyralabs.pingogram.core.ui.sticker

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore

/**
 * The places animating items play in, [size] at once (`docs/PERFORMANCE.md` §4). Stickers and custom emoji wait in line
 * for one ([acquire]). An effect never waits ([borrow]): with none free, the item that has played longest lends its
 * own, holds its frame meanwhile and gets that very place back after. Main thread only, as the players are.
 */
internal class AnimationPlaces(
    size: Int,
) {
    private val free = Semaphore(size)

    /** The places that can be lent, the one played in longest without a pause first. */
    private val playing = LinkedHashSet<Place>()

    val availablePermits: Int get() = free.availablePermits

    /** A place of its own for [owner], waiting in line for it. */
    suspend fun acquire(owner: Any? = null): Place {
        free.acquire()
        return Place(owner).also { playing += it }
    }

    /**
     * A place for an effect over the item [over], now: a free one, else one lent by the item that has played longest,
     * by [over] itself only if no other can. Null if none can lend one. Closing the loan gives the place back.
     */
    fun borrow(over: Any?): AutoCloseable? {
        if (free.tryAcquire()) return AutoCloseable { free.release() }
        val lender = playing.firstOrNull { over == null || it.owner != over } ?: playing.firstOrNull()
        lender?.lend()
        return lender?.let { AutoCloseable(it::takeBack) }
    }

    /** One item's place, from [acquire] until its [release]. */
    inner class Place(
        val owner: Any?,
    ) {
        private val lent = MutableStateFlow(false)
        private var released = false

        /** An effect has it: the item holds its frame until it is back ([awaitReturn]). */
        val isLent: Boolean get() = lent.value

        suspend fun awaitReturn() {
            lent.first { !it }
        }

        /** The item stopped playing or left: its place goes to the next in line, once an effect that has it is over. */
        fun release() {
            released = true
            playing -= this
            if (!isLent) free.release()
        }

        internal fun lend() {
            playing -= this
            lent.value = true
        }

        internal fun takeBack() {
            lent.value = false
            if (released) free.release() else playing += this
        }
    }
}
