package dev.kyralabs.pingogram.feature.chats.ui.downloads

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.domain.model.DownloadPriority
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.FileUpload
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import dev.kyralabs.pingogram.feature.chats.ui.ChatListFixtures.chat
import dev.kyralabs.pingogram.feature.chats.ui.FakeChatRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** [DownloadRowSources]: the chats' titles and the files' states, for the ids asked for, as they change. */
class DownloadRowSourcesTest {
    private val chats = FakeChatRepository()
    private val files = StateFiles()
    private val sources = DownloadRowSources(chats, files)

    @Test
    fun `titles follow the chats asked for, renamed ones included`() =
        runTest {
            chats.chats.value = mapOf(ChatListType.Main to listOf(chat(1), chat(2)))
            val ids = MutableStateFlow(setOf(1L, 3L))

            sources.titles(ids).test {
                assertEquals(mapOf(1L to "Chat 1"), awaitItem())
                ids.value = setOf(1L, 2L)
                assertEquals(mapOf(1L to "Chat 1", 2L to "Chat 2"), awaitItem())
                chats.chats.value = mapOf(ChatListType.Main to listOf(chat(1, title = "Ada"), chat(2)))
                assertEquals(mapOf(1L to "Ada", 2L to "Chat 2"), awaitItem())
            }
        }

    @Test
    fun `states follow the files asked for, none for no files`() =
        runTest {
            val ids = MutableStateFlow(emptySet<Int>())
            files.states.value = mapOf(7 to FileState.Downloading(1, 4, isActive = true))

            sources.states(ids).test {
                assertEquals(emptyMap<Int, FileState>(), awaitItem())
                ids.value = setOf(7)
                assertEquals(mapOf(7 to FileState.Downloading(1, 4, isActive = true)), expectMostRecentItem())
                files.states.value = mapOf(7 to FileState.Downloaded("/f", 4))
                assertEquals(mapOf(7 to FileState.Downloaded("/f", 4)), awaitItem())
            }
        }
}

/** Files whose states the tests set; nothing else is used. */
internal class StateFiles : FileRepository {
    val states = MutableStateFlow<Map<Int, FileState>>(emptyMap())

    override fun observe(fileId: Int): Flow<FileState> = states.map { it[fileId] }.filterNotNull()

    override fun observeUpload(fileId: Int): Flow<FileUpload> = emptyFlow()

    override suspend fun download(
        fileId: Int,
        priority: DownloadPriority,
    ): Outcome<Unit> = Outcome.Success(Unit)

    override suspend fun cancelDownload(fileId: Int): Outcome<Unit> = Outcome.Success(Unit)

    override suspend fun cancelShownDownload(fileId: Int): Outcome<Unit> = Outcome.Success(Unit)
}
