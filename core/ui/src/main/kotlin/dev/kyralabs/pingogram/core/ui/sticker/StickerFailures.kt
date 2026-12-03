package dev.kyralabs.pingogram.core.ui.sticker

import android.graphics.Bitmap
import android.util.Log
import kotlinx.coroutines.CancellationException
import java.util.concurrent.ConcurrentHashMap

/**
 * The sticker files that could not be drawn, and the guard that finds them: sticker files come from the network, and
 * nothing a renderer throws on a malformed one may crash the app. Each decoded animation is [guard]ed once; a file its
 * renderer throws on, or reports at fault ([StickerFrameRenderer.problem]), is then not drawn again until [clear], and
 * [forget] drops it from the decoded cache. With [log] (debug builds), why is logged once per file, in sizes only.
 */
internal class StickerFailures(
    private val log: Boolean,
    private val forget: (fileId: Int) -> Unit,
) {
    private val failed = ConcurrentHashMap.newKeySet<Int>()

    /** Whether file [fileId] failed to draw since the last [clear]. */
    operator fun contains(fileId: Int): Boolean = fileId in failed

    /** [animation], of file [fileId], whose renderers never throw: a frame they cannot draw is not drawn. */
    fun guard(
        fileId: Int,
        animation: StickerAnimation,
    ): StickerAnimation = GuardedAnimation(fileId, animation)

    fun clear() = failed.clear()

    private fun fail(
        fileId: Int,
        problem: String,
    ) {
        forget(fileId)
        if (failed.add(fileId) && log) Log.w(TAG, "A sticker could not be drawn: $problem")
    }

    private inner class GuardedAnimation(
        private val fileId: Int,
        private val animation: StickerAnimation,
    ) : StickerAnimation by animation {
        override fun newRenderer(): StickerFrameRenderer = GuardedRenderer(fileId, animation.newRenderer())
    }

    private inner class GuardedRenderer(
        private val fileId: Int,
        private val renderer: StickerFrameRenderer,
    ) : StickerFrameRenderer {
        override val problem: String? get() = renderer.problem

        @Suppress("TooGenericExceptionCaught") // Untrusted input: no list of exceptions covers a malformed file's.
        override fun render(
            frame: Int,
            bitmap: Bitmap,
        ): Boolean {
            var problem: String? = null
            val drawn =
                try {
                    renderer.render(frame, bitmap).also { if (!it) problem = renderer.problem }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    problem = "${e.javaClass.simpleName}, ${renderer.problem ?: "no sizes"}"
                    false
                }
            problem?.let { fail(fileId, it) }
            return drawn
        }

        override fun release() = renderer.release()
    }

    private companion object {
        const val TAG = "AnimatedStickers"
    }
}
