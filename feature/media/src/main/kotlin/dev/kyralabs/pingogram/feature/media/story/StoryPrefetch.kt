package dev.kyralabs.pingogram.feature.media.story

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.AutoDownloadRules
import dev.kyralabs.pingogram.core.domain.model.StoryContent
import dev.kyralabs.pingogram.core.domain.repository.StoryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Downloads the file of the story that shows next ahead, where the automatic download rules in effect allow its kind
 * and size (`docs/PERFORMANCE.md` §7): nothing on a network whose rules download nothing, as while roaming or with
 * Data Saver on. A download ahead that the rules stop allowing (the network changed) is cancelled, unless its story
 * shows by then: the viewer downloads the story on screen on any network.
 */
internal class StoryPrefetch(
    private val storyRepository: StoryRepository,
    private val rules: Flow<AutoDownloadRules>,
    private val scope: CoroutineScope,
    private val download: (fileId: Int) -> Unit,
    private val cancel: (fileId: Int) -> Unit,
) {
    /** The story whose file was asked for ahead and has not shown yet. */
    private var ahead: Ahead? = null

    init {
        scope.launch {
            rules.collect { rules ->
                val asked = ahead ?: return@collect
                if (rules.fileAhead(asked.content) == null) {
                    ahead = null
                    cancel(asked.fileId)
                }
            }
        }
    }

    /** Asks for the file of story [next], if the rules in effect now allow it. */
    fun ahead(next: StoryKey) {
        scope.launch {
            val found = storyRepository.story(next.chatId, next.storyId).first()
            val story = (found as? Outcome.Success)?.value ?: return@launch
            val fileId = rules.first().fileAhead(story.content) ?: return@launch
            ahead = Ahead(next, fileId, story.content)
            download(fileId)
        }
    }

    /** Story [key] is on screen: its file is the viewer's from here, whatever the rules become. */
    fun shows(key: StoryKey) {
        if (ahead?.key == key) ahead = null
    }

    private class Ahead(
        val key: StoryKey,
        val fileId: Int,
        val content: StoryContent,
    )
}

/**
 * The file of [content] to download before its story shows under these rules: a photo's largest size if [photos], a
 * video's file if [videos] and within the size limit (a size TDLib does not know yet, 0, is within it); else null.
 */
internal fun AutoDownloadRules.fileAhead(content: StoryContent): Int? =
    when (content) {
        is StoryContent.Photo -> {
            content.photo.sizes
                .maxByOrNull { it.width.toLong() * it.height }
                ?.file
                ?.id
                ?.takeIf { photos }
        }

        is StoryContent.Video -> {
            content.file.id.takeIf { videos && content.file.size <= videoSizeLimit }
        }

        else -> {
            null
        }
    }
