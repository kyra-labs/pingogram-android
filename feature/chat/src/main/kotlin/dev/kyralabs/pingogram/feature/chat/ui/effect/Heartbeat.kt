package dev.kyralabs.pingogram.feature.chat.ui.effect

import dev.kyralabs.pingogram.core.ui.haptics.AppHapticEffect
import dev.kyralabs.pingogram.core.ui.haptics.AppHaptics
import kotlinx.coroutines.delay

/** Whether this is the red heart, which has a heartbeat of its own. */
internal val BigEmoji.isHeart: Boolean get() = emoji.removeSuffix(EMOJI_STYLE) == HEART

/**
 * One heartbeat ([BeatMillis]) as the heart's effect starts. It stops early where it is cancelled, as the effect ends
 * or leaves the screen, or where [isNewest] says that another heart's has begun, so two never play at once.
 */
internal suspend fun AppHaptics.beat(isNewest: () -> Boolean) {
    var at = 0L
    for ((beat, millis) in BeatMillis.withIndex()) {
        delay(millis - at)
        at = millis
        if (!isNewest()) return
        perform(AppHapticEffect.Heartbeat(beat))
    }
}

/**
 * The heartbeat, in milliseconds from the effect's first frame: three times a strong beat and a soft one. The owner
 * chose it by feel: the effect's small hearts fall for over three seconds without a beat of their own.
 */
internal val BeatMillis = listOf(0L, 170L, 800L, 970L, 1_600L, 1_770L)

private const val HEART = "\u2764"

/** The variation selector that asks for a symbol's emoji style; Telegram sends the heart with and without it. */
private const val EMOJI_STYLE = "\uFE0F"
