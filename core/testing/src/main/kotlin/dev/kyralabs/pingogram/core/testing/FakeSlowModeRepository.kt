package dev.kyralabs.pingogram.core.testing

import dev.kyralabs.pingogram.core.domain.model.SlowMode
import dev.kyralabs.pingogram.core.domain.repository.SlowModeRepository
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * A [SlowModeRepository] for tests: the slow mode of each chat in [slowModes] (none for a chat not in it), no answer
 * at all for a chat in [unknown], as when the request fails, and the chats asked about in [asked].
 */
class FakeSlowModeRepository : SlowModeRepository {
    val slowModes = mutableMapOf<Long, SlowMode>()
    val unknown = mutableSetOf<Long>()
    val asked = mutableListOf<Long>()
    val refreshed = mutableListOf<Long>()

    override fun slowMode(chatId: Long): Flow<SlowMode?> =
        flow {
            asked += chatId
            if (chatId in unknown) awaitCancellation()
            emit(slowModes[chatId])
        }

    override fun refresh(chatId: Long) {
        refreshed += chatId
    }
}
