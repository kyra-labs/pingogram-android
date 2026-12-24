package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import dev.kyralabs.pingogram.core.ui.time.announcedCountdownSeconds
import dev.kyralabs.pingogram.core.ui.time.timeLeft
import dev.kyralabs.pingogram.core.ui.time.wholeSecondsRoundedUp
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The whole seconds left of [wait], rounded up, 0 once it is over or without one. It counts only while it is
 * composed, so nothing ticks for a message off screen, and it wakes once per second, when the number changes.
 * With [spoken] it moves in the steps screen readers hear ([announcedCountdownSeconds]).
 */
@Composable
internal fun rememberResendSeconds(
    wait: ResendWait?,
    spoken: Boolean = false,
): LongState {
    val seconds = remember(wait, spoken) { mutableLongStateOf(wait.secondsLeft(spoken)) }
    if (wait != null) {
        LaunchedEffect(wait, spoken) {
            while (true) {
                val left = wait.until.timeLeft()
                seconds.longValue = wait.secondsLeft(spoken)
                if (!left.isPositive()) break
                // To the moment the rounded-up number drops by one.
                delay((left - (left.wholeSecondsRoundedUp() - 1).seconds).coerceAtLeast(MIN_STEP))
            }
        }
    }
    return seconds
}

private fun ResendWait?.secondsLeft(spoken: Boolean): Long {
    val left = this?.until?.timeLeft()?.wholeSecondsRoundedUp() ?: 0
    return if (spoken) announcedCountdownSeconds(left) else left
}

private val MIN_STEP = 1.milliseconds
