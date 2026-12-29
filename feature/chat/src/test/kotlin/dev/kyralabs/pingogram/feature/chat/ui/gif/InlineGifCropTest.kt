package dev.kyralabs.pingogram.feature.chat.ui.gif

import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.TransferStates
import dev.kyralabs.pingogram.feature.chat.ui.content.ContentPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.content.MessageAnimation
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import android.graphics.Matrix as ViewMatrix
import androidx.compose.ui.graphics.Matrix as ComposeMatrix

/**
 * A GIF playing in its bubble on a 360 dp phone covers the bubble's box at its own shape, cropped like its still: the
 * transform of its `TextureView`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xxhdpi")
class InlineGifCropTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var report: ((IntSize) -> Unit)? = null

    private val players =
        object : GifPlayers {
            override suspend fun play(
                path: String,
                surface: Surface,
                onDisplaySize: (IntSize) -> Unit,
            ) {
                report = onDisplaySize
                awaitCancellation()
            }

            override fun close() = Unit
        }

    @Test
    fun `a square GIF covers its box at its own shape`() {
        show(width = 500, height = 500)

        val box = box()
        assertTransform(IntSize(500, 500), box)
        val (scaleX, scaleY) = scale()
        assertEquals("square on screen", box.width * scaleX, box.height * scaleY, 1f)
    }

    @Test
    fun `a very wide GIF is cropped at its sides, not squeezed`() {
        show(width = 4000, height = 400)

        val box = box()
        val (scaleX, scaleY) = scale()
        assertTrue("scale x $scaleX", scaleX > 1f)
        assertEquals(1f, scaleY, 0f)
        assertEquals(box.height * 10f / box.width, scaleX, TOLERANCE)
        assertTransform(IntSize(4000, 400), box)
    }

    @Test
    fun `a very tall GIF is cropped at top and bottom, not squeezed`() {
        show(width = 400, height = 4000)

        val box = box()
        val (scaleX, scaleY) = scale()
        assertEquals(1f, scaleX, 0f)
        assertTrue("scale y $scaleY", scaleY > 1f)
        assertEquals(box.width * 10f / box.height, scaleY, TOLERANCE)
        assertTransform(IntSize(400, 4000), box)
    }

    @Test
    fun `once the file says its size is wider than the message's, the GIF keeps the file's shape`() {
        show(width = 500, height = 500)
        val box = box()
        assertTransform(IntSize(500, 500), box)

        play(IntSize(1280, 720))

        assertEquals(box, box())
        assertTransform(IntSize(1280, 720), box)
    }

    @Test
    fun `once the file says it is turned on its side, the GIF keeps the turned shape`() {
        show(width = 500, height = 500)
        val box = box()

        play(checkNotNull(videoDisplaySize(1280, 720, rotation = 90)))

        assertTransform(IntSize(720, 1280), box)
        val (scaleX, scaleY) = scale()
        assertEquals(1f, scaleX, 0f)
        assertTrue("scale y $scaleY", scaleY > 1f)
    }

    /** A downloaded GIF of [width] × [height] in a bubble as wide as a 360 dp conversation makes it. */
    private fun show(
        width: Int,
        height: Int,
    ) {
        val content =
            ContentPreviewData.animation(minithumbnail = null).let {
                it.copy(animation = it.animation.copy(width = width, height = height))
            }
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                val scope = rememberCoroutineScope()
                val gifs =
                    remember {
                        val state = FileState.Downloaded(path = "/files/animations/cats.mp4", size = 1_000L)
                        val files = mutableStateOf(persistentMapOf(content.animation.file.id to state))
                        ChatGifs(
                            TransferStates(files, mutableStateOf(persistentMapOf())),
                            InlineGifs(cap = 1, players, scope),
                        )
                    }
                CompositionLocalProvider(LocalChatGifs provides gifs) {
                    Box(Modifier.widthIn(max = BUBBLE_WIDTH)) { MessageAnimation(content, onOpen = {}) }
                }
            }
        }
        composeRule.waitForIdle()
    }

    /** Robolectric never makes a surface available, so this does, and the player reports [size] for the file. */
    private fun play(size: IntSize) {
        composeRule.runOnIdle {
            val view = textureView()
            checkNotNull(view.surfaceTextureListener)
                .onSurfaceTextureAvailable(SurfaceTexture(0), view.width, view.height)
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle { checkNotNull(report) { "The GIF never played" }(size) }
        composeRule.waitForIdle()
    }

    private fun box(): IntSize = composeRule.runOnIdle { textureView().let { IntSize(it.width, it.height) } }

    private fun transform(): FloatArray =
        composeRule.runOnIdle {
            FloatArray(VALUES).also { textureView().getTransform(ViewMatrix()).getValues(it) }
        }

    private fun scale(): Pair<Float, Float> = transform().let { it[ViewMatrix.MSCALE_X] to it[ViewMatrix.MSCALE_Y] }

    /** The view is transformed as [video] in [box] asks. */
    private fun assertTransform(
        video: IntSize,
        box: IntSize,
    ) {
        val expected = gifCropTransform(video, box) ?: ComposeMatrix()
        val actual = transform()
        listOf(
            ViewMatrix.MSCALE_X to ComposeMatrix.ScaleX,
            ViewMatrix.MSCALE_Y to ComposeMatrix.ScaleY,
            ViewMatrix.MTRANS_X to ComposeMatrix.TranslateX,
            ViewMatrix.MTRANS_Y to ComposeMatrix.TranslateY,
        ).forEach { (view, compose) ->
            assertEquals("value $view", expected.values[compose], actual[view], TOLERANCE)
        }
    }

    private fun textureView(): TextureView =
        checkNotNull(find(composeRule.activity.window.decorView)) { "No TextureView" }

    private fun find(view: View): TextureView? =
        when (view) {
            is TextureView -> view
            is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
            else -> null
        }

    private companion object {
        /** At most 80% of the conversation's width: about 269 dp at 360 dp. */
        val BUBBLE_WIDTH = 269.dp
        const val TOLERANCE = 0.01f
        const val VALUES = 9
    }
}
