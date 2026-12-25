package dev.kyralabs.pingogram.core.testing

import android.graphics.Bitmap
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.CustomEmoji
import dev.kyralabs.pingogram.core.domain.model.DownloadPriority
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.FileUpload
import dev.kyralabs.pingogram.core.domain.model.Sticker
import dev.kyralabs.pingogram.core.domain.model.StickerFormat
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import dev.kyralabs.pingogram.core.ui.sticker.AnimatedStickers
import dev.kyralabs.pingogram.core.ui.sticker.CustomEmojiRenderer
import dev.kyralabs.pingogram.core.ui.sticker.StickerAnimation
import dev.kyralabs.pingogram.core.ui.sticker.StickerFrameRenderer
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.AbstractLongTimeSource
import kotlin.time.DurationUnit

/**
 * Animated emoji statuses for tests, with the ids 1 to [count], each a second long and blank: they play on the clock
 * [now] (in milliseconds) and record the frames they draw ([frames], [turns]).
 */
class AnimatedEmojiStatuses(
    count: Int,
    now: () -> Long,
) {
    /** Settings → Stickers and emoji → "Loop animated stickers". */
    val loop = MutableStateFlow(true)

    /** Power saving holds stickers still. */
    val still = MutableStateFlow(false)

    private val drawn = mutableMapOf<Long, MutableList<Int>>()

    /** Knows them all. */
    val renderer: CustomEmojiRenderer =
        CustomEmojiRenderer(
            AnimatedStickers(
                files = Files,
                decoder = { file -> Animation(file.name.toLong()) },
                renderDispatcher = Dispatchers.Unconfined,
                still = still,
                loop = loop,
                timeSource =
                    object : AbstractLongTimeSource(DurationUnit.MILLISECONDS) {
                        override fun read() = now()
                    },
            ),
        ) { _, _ -> null }.apply { emoji = (1L..count).associateWith(::customEmoji).toImmutableMap() }

    /** The frames status [id] drew so far, in turn: its first one also for the cache, before it plays. */
    fun frames(id: Long): List<Int> = drawn[id].orEmpty()

    /** How often status [id] went through its last frame. */
    fun turns(id: Long): Int = frames(id).count { it == LAST_FRAME }

    private fun customEmoji(id: Long) =
        CustomEmoji(
            id = id,
            sticker =
                Sticker(
                    setId = 1,
                    width = 100,
                    height = 100,
                    emoji = "⭐",
                    format = StickerFormat.Tgs,
                    thumbnail = null,
                    file = FileRef(id.toInt(), size = 1_000),
                ),
            needsRepainting = false,
        )

    private inner class Animation(
        private val id: Long,
    ) : StickerAnimation {
        override val frameCount = LAST_FRAME + 1
        override val frameRate = 30f
        override val byteCount = 1

        override fun newRenderer() =
            StickerFrameRenderer { frame: Int, _: Bitmap ->
                drawn.getOrPut(id, ::mutableListOf) += frame
                true
            }
    }

    /** Every file is on the device, named by its id. */
    private object Files : FileRepository {
        override fun observe(fileId: Int): Flow<FileState> = flowOf(FileState.Downloaded("$fileId", size = 1_000))

        override fun observeUpload(fileId: Int): Flow<FileUpload> = emptyFlow()

        override suspend fun download(
            fileId: Int,
            priority: DownloadPriority,
        ): Outcome<Unit> = Outcome.Success(Unit)

        override suspend fun cancelDownload(fileId: Int): Outcome<Unit> = Outcome.Success(Unit)

        override suspend fun cancelShownDownload(fileId: Int): Outcome<Unit> = Outcome.Success(Unit)
    }

    companion object {
        /** How long one turn takes. */
        const val TURN_MILLIS = 1_000L

        /** The last of a second's frames at 30 frames per second. */
        const val LAST_FRAME = 29

        /** What a status that plays twice draws after its first frame: two turns, then the first frame, resting. */
        val TWO_TURNS: List<Int> = (1..LAST_FRAME) + (0..LAST_FRAME) + 0
    }
}
