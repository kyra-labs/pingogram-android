package dev.kyralabs.pingogram.core.testing

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.repository.ChatListSettings
import dev.kyralabs.pingogram.core.domain.repository.ChatListSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.FolderTabStyle
import dev.kyralabs.pingogram.core.domain.repository.SwipeAction
import kotlinx.coroutines.flow.MutableStateFlow

/** [ChatListSettingsRepository] in memory, with the app's defaults at first; saving fails with [failure] while set. */
class FakeChatListSettingsRepository(
    settings: ChatListSettings = ChatListSettings(),
) : ChatListSettingsRepository {
    override val settings = MutableStateFlow(settings)

    var failure: DomainError? = null

    override suspend fun setShowStories(show: Boolean): Outcome<Unit> {
        failure?.let { return Outcome.Failure(it) }
        settings.value = settings.value.copy(showStories = show)
        return Outcome.Success(Unit)
    }

    override suspend fun setSwipeActions(
        start: SwipeAction,
        end: SwipeAction,
    ): Outcome<Unit> {
        failure?.let { return Outcome.Failure(it) }
        settings.value = settings.value.copy(startSwipe = start, endSwipe = end)
        return Outcome.Success(Unit)
    }

    override suspend fun setSwipeChangesFolder(changes: Boolean): Outcome<Unit> {
        failure?.let { return Outcome.Failure(it) }
        settings.value = settings.value.copy(swipeChangesFolder = changes)
        return Outcome.Success(Unit)
    }

    override suspend fun setShowEditFoldersButton(show: Boolean): Outcome<Unit> {
        failure?.let { return Outcome.Failure(it) }
        settings.value = settings.value.copy(showEditFoldersButton = show)
        return Outcome.Success(Unit)
    }

    override suspend fun setShowChatTypeIcons(show: Boolean): Outcome<Unit> {
        failure?.let { return Outcome.Failure(it) }
        settings.value = settings.value.copy(showChatTypeIcons = show)
        return Outcome.Success(Unit)
    }

    override suspend fun setFolderTabStyle(style: FolderTabStyle): Outcome<Unit> {
        failure?.let { return Outcome.Failure(it) }
        settings.value = settings.value.copy(folderTabStyle = style)
        return Outcome.Success(Unit)
    }

    override suspend fun setCatchUpIncludesMuted(include: Boolean): Outcome<Unit> {
        failure?.let { return Outcome.Failure(it) }
        settings.value = settings.value.copy(catchUpIncludesMuted = include)
        return Outcome.Success(Unit)
    }

    override suspend fun setShowFolderTabCounters(show: Boolean): Outcome<Unit> {
        failure?.let { return Outcome.Failure(it) }
        settings.value = settings.value.copy(showFolderTabCounters = show)
        return Outcome.Success(Unit)
    }

    override suspend fun setFolderTabCountersIncludeMuted(include: Boolean): Outcome<Unit> {
        failure?.let { return Outcome.Failure(it) }
        settings.value = settings.value.copy(folderTabCountersIncludeMuted = include)
        return Outcome.Success(Unit)
    }

    override suspend fun setFolderTabsAtBottom(atBottom: Boolean): Outcome<Unit> {
        failure?.let { return Outcome.Failure(it) }
        settings.value = settings.value.copy(folderTabsAtBottom = atBottom)
        return Outcome.Success(Unit)
    }

    override suspend fun setShowDraftsButton(show: Boolean): Outcome<Unit> {
        failure?.let { return Outcome.Failure(it) }
        settings.value = settings.value.copy(showDraftsButton = show)
        return Outcome.Success(Unit)
    }

    override suspend fun setShowCatchUp(show: Boolean): Outcome<Unit> {
        failure?.let { return Outcome.Failure(it) }
        settings.value = settings.value.copy(showCatchUp = show)
        return Outcome.Success(Unit)
    }

    override suspend fun setShowHolidayDecorations(show: Boolean): Outcome<Unit> {
        failure?.let { return Outcome.Failure(it) }
        settings.value = settings.value.copy(showHolidayDecorations = show)
        return Outcome.Success(Unit)
    }
}
