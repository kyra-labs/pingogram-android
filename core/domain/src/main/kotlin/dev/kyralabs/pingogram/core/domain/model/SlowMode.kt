package dev.kyralabs.pingogram.core.domain.model

import kotlin.time.ComparableTimeMark
import kotlin.time.Duration

/**
 * A group's slow mode as it applies to the user (`docs/TDLIB.md` "Slow mode"): one message every [delaySeconds], and
 * the moment the user may send the next one ([sendAllowedAt], on a clock that keeps running while the device
 * sleeps); null while the user may send. Telegram decides who has to wait: administrators and members whose boosts
 * lift the limit never do.
 */
data class SlowMode(
    val delaySeconds: Int,
    val sendAllowedAt: ComparableTimeMark?,
) {
    /** How long the user still has to wait; zero while the user may send. */
    val wait: Duration get() = sendAllowedAt?.let { -it.elapsedNow() }?.coerceAtLeast(Duration.ZERO) ?: Duration.ZERO
}
