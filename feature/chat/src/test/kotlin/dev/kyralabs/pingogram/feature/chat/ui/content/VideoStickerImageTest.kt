package dev.kyralabs.pingogram.feature.chat.ui.content

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.Sticker
import dev.kyralabs.pingogram.core.domain.model.StickerFormat
import dev.kyralabs.pingogram.core.ui.sticker.AnimatedStickers
import dev.kyralabs.pingogram.core.ui.sticker.LocalAnimatedStickers
import dev.kyralabs.pingogram.core.ui.sticker.StickerAnimation
import dev.kyralabs.pingogram.core.ui.sticker.StickerFrameRenderer
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.FakeFileRepository
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A video sticker plays in a message where the device can play it (`docs/adr/0048-animated-content-plays-in-the-
 * chat.md`); elsewhere, and outside messages, it keeps what stands in for it, and its file is not fetched to play.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class VideoStickerImageTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule(order = 2)
    val folder = TemporaryFolder()

    private val files = FakeFileRepository()

    @Test
    fun `a video sticker in a message plays where the device can`() {
        show(playsVideo = true, playVideo = true)

        // Its first frame covers the emoji that stood in for it, which then leaves the composition.
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodesWithText(EMOJI).fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun `a video sticker keeps its stand-in where the device cannot play it, and its file is not fetched`() {
        show(playsVideo = false, playVideo = true)

        composeRule.onNodeWithText(EMOJI).assertExists()
        assertFalse(FILE_ID in files.observed)
    }

    @Test
    fun `a video sticker outside a message keeps its stand-in, as in the sticker panel`() {
        show(playsVideo = true, playVideo = false)

        composeRule.onNodeWithText(EMOJI).assertExists()
        assertFalse(FILE_ID in files.observed)
    }

    private fun show(
        playsVideo: Boolean,
        playVideo: Boolean,
    ) {
        files.files.value = mapOf(FILE_ID to FileState.Downloaded(folder.newFile("sticker.webm").path, size = 100))
        val stickers = AnimatedStickers(files, decoder = { VideoAnimation }, videoPlayable = { playsVideo })
        composeRule.setContent {
            CompositionLocalProvider(LocalAnimatedStickers provides stickers) {
                PingogramTheme(dynamicColor = false) {
                    StickerImage(VIDEO, DpSize(SIDE.dp, SIDE.dp), playVideo = playVideo)
                }
            }
        }
        composeRule.waitForIdle()
    }

    /** A video sticker whose frames are all opaque. */
    private object VideoAnimation : StickerAnimation {
        override val frameCount = 2
        override val frameRate = 30f
        override val byteCount = 1
        override val isVideo = true

        override fun newRenderer() =
            StickerFrameRenderer { _, bitmap: Bitmap ->
                bitmap.eraseColor(android.graphics.Color.WHITE)
                true
            }
    }

    private companion object {
        const val EMOJI = "🐱"
        const val SIDE = 160
        const val FILE_ID = 7
        const val TIMEOUT_MILLIS = 5_000L
        val VIDEO =
            Sticker(
                setId = 1,
                width = 512,
                height = 512,
                emoji = EMOJI,
                format = StickerFormat.Webm,
                thumbnail = null,
                file = FileRef(FILE_ID, 1_000),
            )
    }
}
