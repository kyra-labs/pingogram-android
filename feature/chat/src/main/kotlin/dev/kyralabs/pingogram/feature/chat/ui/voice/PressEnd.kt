package dev.kyralabs.pingogram.feature.chat.ui.voice

import androidx.compose.ui.input.pointer.PointerInputChange

/** How a press ends: the finger [Lifted], or the system has [Taken] the touch, as for a back swipe. */
internal enum class PressEnd {
    Lifted,
    Taken,
    ;

    companion object {
        /** The end that [change] is, before anything here consumes it: a taken touch's release comes consumed. */
        fun of(change: PointerInputChange?): PressEnd? =
            when {
                change == null -> Taken
                change.pressed -> null
                change.isConsumed -> Taken
                else -> Lifted
            }
    }
}
