package dev.kyralabs.pingogram.core.domain.model

import kotlin.time.ComparableTimeMark
import kotlin.time.Duration

/**
 * A group's slow mode as it applies to the user (`docs/TDLIB.md` "Slow mode"): one message every [delaySeconds], and
 * the moment the user may send the next one ([sendAllowedAt], on a clock that keeps running while the device
 * sleeps); null while the user may send. There is one only where the limit applies to the user: never for the
 * group's owner, an administrator or a member whose boosts lift it. So a value always means "one message at a time".
 */
data class SlowMode(
    val delaySeconds: Int,
    val sendAllowedAt: ComparableTimeMark?,
) {
    /** How long the user still has to wait; zero while the user may send. */
    val wait: Duration get() = sendAllowedAt?.let { -it.elapsedNow() }?.coerceAtLeast(Duration.ZERO) ?: Duration.ZERO
}
