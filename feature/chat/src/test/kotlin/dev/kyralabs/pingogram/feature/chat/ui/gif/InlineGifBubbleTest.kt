package dev.kyralabs.pingogram.feature.chat.ui.gif

import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.IntSize
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.TransferStates
import dev.kyralabs.pingogram.feature.chat.ui.content.ContentPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.content.MessageAnimation
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A GIF bubble in the conversation (`docs/adr/0048-animated-content-plays-in-the-chat.md`): it plays on a surface of
 * its own once its file is on the device, and keeps its still while it is not, or while it is hidden.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class InlineGifBubbleTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val gif = ContentPreviewData.animation(minithumbnail = null)
    private val played = mutableListOf<String>()

    @Test
    fun `a GIF whose file is on the device gets its surface to play on`() {
        show(gif, FileState.Downloaded(path = PATH, size = SIZE))

        // Robolectric never makes a TextureView's surface available, so the GIF's frames are the phone's to show.
        assertEquals(1, textureViews())
    }

    @Test
    fun `a GIF whose file is not on the device keeps its still`() {
        show(gif, FileState.NotDownloaded(size = SIZE, canBeDownloaded = true))

        assertEquals(0, textureViews())
        assertEquals(emptyList<String>(), played)
    }

    @Test
    fun `a GIF keeps its still until the conversation's GIFs are set up, then gets its surface`() {
        show(gif, FileState.Downloaded(path = PATH, size = SIZE), setUp = false)
        val before = textureViews()

        val gifs = checkNotNull(shown)
        composeRule.runOnIdle { gifs.gifs = InlineGifs(cap = 1, recording, checkNotNull(shownScope)) }
        composeRule.waitForIdle()

        assertEquals(0, before)
        assertEquals(1, textureViews())
    }

    @Test
    fun `a GIF under a spoiler keeps its still`() {
        show(gif.copy(hasSpoiler = true), FileState.Downloaded(path = PATH, size = SIZE))

        assertEquals(0, textureViews())
    }

    /** Players that record what they play. */
    private val recording =
        object : GifPlayers {
            override suspend fun play(
                path: String,
                surface: Surface,
                onDisplaySize: (IntSize) -> Unit,
            ) {
                played += path
                awaitCancellation()
            }

            override fun close() = Unit
        }

    /** The conversation's GIFs [show] composed, and the scope they play in. */
    private var shown: ChatGifs? = null
    private var shownScope: CoroutineScope? = null

    /**
     * [content] in the conversation's GIFs, its file in [state], played by players that record what they play; with
     * those GIFs set up from the start unless not [setUp].
     */
    private fun show(
        content: MessageContent.Animation,
        state: FileState,
        setUp: Boolean = true,
    ) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                val scope = rememberCoroutineScope()
                val gifs =
                    remember {
                        val files = mutableStateOf(persistentMapOf(content.animation.file.id to state))
                        ChatGifs(
                            TransferStates(files, mutableStateOf(persistentMapOf())),
                            InlineGifs(cap = 1, recording, scope).takeIf { setUp },
                        )
                    }
                shown = gifs
                shownScope = scope
                CompositionLocalProvider(LocalChatGifs provides gifs) { MessageAnimation(content, onOpen = {}) }
            }
        }
        composeRule.waitForIdle()
    }

    private fun textureViews(): Int = countTextureViews(composeRule.activity.window.decorView)

    private fun countTextureViews(view: View): Int =
        when (view) {
            is TextureView -> 1
            is ViewGroup -> (0 until view.childCount).sumOf { countTextureViews(view.getChildAt(it)) }
            else -> 0
        }

    private companion object {
        const val PATH = "/files/animations/cats.mp4"
        const val SIZE = 1_000L
    }
}
