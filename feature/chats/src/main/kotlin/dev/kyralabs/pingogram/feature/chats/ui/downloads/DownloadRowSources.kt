package dev.kyralabs.pingogram.feature.chats.ui.downloads

import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.runningFold
import javax.inject.Inject

/**
 * What the Downloads page's rows show beside the list's own files: their chats' titles and the progress of the files
 * still downloading, each followed only for the rows loaded (`docs/PERFORMANCE.md`).
 */
class DownloadRowSources
    @Inject
    constructor(
        private val chats: ChatRepository,
        private val files: FileRepository,
    ) {
        /** The titles of the chats [chatIds] names, by chat id, as they change; a chat not known yet is absent. */
        @OptIn(ExperimentalCoroutinesApi::class)
        fun titles(chatIds: Flow<Set<Long>>): Flow<Map<Long, String>> =
            chatIds
                .distinctUntilChanged()
                .flatMapLatest { ids -> chats.chats(ids) }
                .map { chats -> chats.mapValues { (_, chat) -> chat.title } }
                .distinctUntilChanged()

        /**
         * The states of the files [fileIds] names, by file id, as they change: one [FileRepository.observe] per file,
         * each change putting that one file into the map. A file not reported yet is absent.
         */
        @OptIn(ExperimentalCoroutinesApi::class)
        fun states(fileIds: Flow<Set<Int>>): Flow<Map<Int, FileState>> =
            fileIds
                .distinctUntilChanged()
                .flatMapLatest { ids ->
                    if (ids.isEmpty()) {
                        flowOf(emptyMap())
                    } else {
                        ids
                            .map { id -> files.observe(id).map { state -> id to state } }
                            .merge()
                            .runningFold(emptyMap<Int, FileState>()) { states, (id, state) -> states + (id to state) }
                    }
                }
    }
