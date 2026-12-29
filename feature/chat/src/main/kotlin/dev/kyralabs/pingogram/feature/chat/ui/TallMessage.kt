package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Immutable
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Where a lifted message taller than its room is as its menu opens and closes (`docs/DESIGN_SYSTEM.md` §6 "Message
 * actions"), in the menu's own pixels ([MenuLayout]): the [whole] message where the list had it as it was lifted, the
 * part of it the list shows now ([shown]), the [room] the reactions and the menu leave it, and the [shift] it moves by
 * to have the pressed line there. The list scrolls along with it: `moved` is how far down that moved the original.
 */
@Immutable
internal data class TallMessage(
    val whole: Span,
    val shown: Span,
    val room: Span,
    val shift: Int = 0,
) {
    /**
     * The message moved by as little as leaves the line pressed at [pressed] (the middle of what is [shown] for a key)
     * in its room, a [line]'s height from the edges, and [kept] pixels of the message. One that [fitted] above the menu
     * as it opened, which grew since, goes on from there: from the room's top, up only as far as that line needs.
     */
    fun keeping(
        pressed: Int?,
        line: Int,
        kept: Int,
        fitted: Boolean = false,
    ): TallMessage {
        val at = pressed ?: ((shown.top + shown.bottom) / 2)
        val lowest = min(room.bottom - line - at, room.bottom - kept - whole.top)
        if (fitted) return copy(shift = min(room.top - whole.top, max(lowest, room.bottom - whole.bottom)))
        val highest = max(room.top + line - at, room.top + kept - whole.bottom)
        return copy(shift = min(0, lowest).coerceAtLeast(highest))
    }

    /** The furthest it scrolls back, to its start (0 or less), from where it is as the menu opens. */
    val scrollStart: Float get() = min(0, whole.top + shift - room.top).toFloat()

    /** The furthest it scrolls on, to its end (0 or more). */
    val scrollEnd: Float get() = max(0, whole.bottom + shift - room.bottom).toFloat()

    /** Its top at [progress] from its place in the list (0), which [moved] it, to its room's (1), [scrolled] there. */
    fun top(
        progress: Float,
        scrolled: Float,
        moved: Int = 0,
    ): Int = whole.top + moved + (behind(scrolled, moved) * -progress).roundToInt()

    /** How far the original is below it in its room, [scrolled] there: what the list, which [moved] it, scrolls on. */
    fun behind(
        scrolled: Float,
        moved: Int,
    ): Int = moved - shift + scrolled.roundToInt()

    /** The part of it that shows in its room, [scrolled]: all the room but where it starts or ends in it. */
    fun inRoom(scrolled: Float): Span {
        val top = top(progress = 1f, scrolled)
        return Span(max(top, room.top), min(top + whole.height, room.bottom))
    }

    /** The part of it that shows at [progress] from the list's to its room's: only its edges move. */
    fun window(
        progress: Float,
        scrolled: Float,
    ): Span {
        val end = inRoom(scrolled)
        return Span(
            shown.top + ((end.top - shown.top) * progress).roundToInt(),
            shown.bottom + ((end.bottom - shown.bottom) * progress).roundToInt(),
        )
    }

    /** A stretch of the menu's height, from [top] down to [bottom]. */
    @Immutable
    data class Span(
        val top: Int,
        val bottom: Int,
    ) {
        val height: Int get() = bottom - top
    }
}
