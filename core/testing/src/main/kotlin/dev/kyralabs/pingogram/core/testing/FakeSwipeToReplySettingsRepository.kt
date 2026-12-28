package dev.kyralabs.pingogram.core.testing

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection
import dev.kyralabs.pingogram.core.domain.repository.SwipeToReplySettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow

/** [SwipeToReplySettingsRepository] in memory, toward the end at first, as in the app. */
class FakeSwipeToReplySettingsRepository(
    direction: SwipeToReplyDirection = SwipeToReplyDirection.TowardEnd,
) : SwipeToReplySettingsRepository {
    override val direction = MutableStateFlow(direction)

    override suspend fun setDirection(direction: SwipeToReplyDirection): Outcome<Unit> {
        this.direction.value = direction
        return Outcome.Success(Unit)
    }
}
