package dev.kyralabs.pingogram.core.testing

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.domain.repository.MessageMenuSettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow

/** [MessageMenuSettingsRepository] in memory, next to the message at first, as in the app. */
class FakeMessageMenuSettingsRepository(
    style: MessageMenuStyle = MessageMenuStyle.NextToMessage,
) : MessageMenuSettingsRepository {
    override val style = MutableStateFlow(style)

    override suspend fun setStyle(style: MessageMenuStyle): Outcome<Unit> {
        this.style.value = style
        return Outcome.Success(Unit)
    }
}
