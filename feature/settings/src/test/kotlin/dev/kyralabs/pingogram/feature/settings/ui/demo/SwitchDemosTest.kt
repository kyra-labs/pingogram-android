package dev.kyralabs.pingogram.feature.settings.ui.demo

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import dev.kyralabs.pingogram.core.domain.model.DownloadPriority
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.FileUpload
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import dev.kyralabs.pingogram.core.testing.windowFrames
import dev.kyralabs.pingogram.core.ui.sticker.AnimatedStickers
import dev.kyralabs.pingogram.core.ui.sticker.LocalAnimatedStickers
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.settings.ui.MessagePreviewDemo
import dev.kyralabs.pingogram.feature.settings.ui.RecompositionCounter
import dev.kyralabs.pingogram.feature.settings.ui.chatlist.CompactListDemo
import dev.kyralabs.pingogram.feature.settings.ui.setAnimatorDurationScale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The drawings below "Compact chat list" ([CompactListDemo]) and "Message previews" ([MessagePreviewDemo]): still as
 * their page opens, a tap on the switch moves them once to what it is now, and there they rest.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class SwitchDemosTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var on by mutableStateOf(false)
    private var opening by mutableIntStateOf(0)
    private lateinit var demo: SwitchDemo

    @After
    fun turnAnimationsOn() = setAnimatorDurationScale(1f)

    @Test
    fun `the chat list ends as the page opens with it, on and off`() =
        assertEndsAsOpened { CompactListDemo(compact = on) }

    @Test
    fun `the notification ends as the page opens with it, on and off`() =
        assertEndsAsOpened { MessagePreviewDemo(showPreview = on, enabled = true) }

    @Test
    fun `the chat list draws nothing at rest and never composes as it moves`() =
        assertMovesWithoutComposing("CompactListDemo") { CompactListDemo(compact = on) }

    @Test
    fun `the notification draws nothing at rest and never composes as it fades`() =
        assertMovesWithoutComposing("MessagePreviewDemo") { MessagePreviewDemo(showPreview = on, enabled = true) }

    @Test
    fun `turning it on plays once and rests`() {
        showDemo()

        on = true
        val places = List(FRAMES) { frame() }

        assertTrue("it jumped: $places", places.count { it > 0f && it < 1f } > 1)
        val wentBack = places.zipWithNext().any { (before, now) -> before >= 1f && now < HALF }
        assertFalse("it went back: $places", wentBack)
        assertRestsAt(1f)
    }

    @Test
    fun `quick taps end on the last one`() {
        showDemo()

        repeat(QUICK_TAPS) {
            on = !on
            repeat(QUICK_FRAMES) { frame() }
        }
        assertTrue(on)
        repeat(FRAMES) { frame() }

        assertRestsAt(1f)
    }

    @Test
    fun `with reduced motion it is there at once`() {
        setAnimatorDurationScale(0f)
        showDemo()

        on = true

        assertEquals(setOf(1f), List(FRAMES) { frame() }.drop(1).toSet())
    }

    @Test
    fun `while power saving holds stickers still it is there at once`() {
        showDemo(AnimatedStickers(NoFiles, decoder = { null }, still = MutableStateFlow(true)))

        on = true

        assertEquals(setOf(1f), List(FRAMES) { frame() }.drop(1).toSet())
    }

    @Test
    fun `while stickers move it plays`() {
        showDemo(AnimatedStickers(NoFiles, decoder = { null }))

        on = true
        val places = List(FRAMES) { frame() }

        assertTrue("it jumped: $places", places.count { it > 0f && it < 1f } > 1)
        assertRestsAt(1f)
    }

    private fun assertEndsAsOpened(content: @Composable () -> Unit) {
        composeRule.setContent { PingogramTheme(dynamicColor = false) { key(opening) { content() } } }
        val off = opened(with = false)
        val shown = opened(with = true)
        assertFalse(off.sameAs(shown))

        on = false
        assertTrue("turned off", picture().sameAs(off))
        on = true
        assertTrue("turned on", picture().sameAs(shown))
    }

    private fun assertMovesWithoutComposing(
        name: String,
        content: @Composable () -> Unit,
    ) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { PingogramTheme(dynamicColor = false) { content() } }
        composeRule.windowFrames(FRAME_MILLIS * 2)
        assertEquals("as it opens", 0, composeRule.windowFrames(PLAY_MILLIS))

        val counter = RecompositionCounter()
        counter.start()
        // The counter knows a composable from its first recomposition on.
        on = true
        composeRule.windowFrames(PLAY_MILLIS)
        counter.reset()
        on = false
        assertTrue("it jumped", pictures().zipWithNext().count { (before, now) -> !now.sameAs(before) } > 1)

        assertEquals("only for the tap", 1, counter.recomposedOwnFunctions.count { it.endsWith(".$name") })
        assertEquals("after a tap", 0, composeRule.windowFrames(PLAY_MILLIS))
        // A text that fades only changes its layer, which asks the window for no frame that shows here.
        assertTrue("after a tap", pictures().let { rest -> rest.all { it.sameAs(rest.first()) } })
    }

    /** What the frames show for as long as a demo may play. */
    private fun pictures(): List<Bitmap> =
        List(FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            picture()
        }

    private fun showDemo(stickers: AnimatedStickers? = null) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAnimatedStickers provides stickers) {
                PingogramTheme(dynamicColor = false) {
                    val motion = MaterialTheme.motionScheme
                    demo = remember { SwitchDemo(on, motion.defaultSpatialSpec()) }
                    PlayOnPick(demo, on)
                }
            }
        }
        assertRestsAt(0f)
    }

    private fun assertRestsAt(place: Float) = assertEquals(setOf(place), List(FRAMES) { frame() }.toSet())

    private fun opened(with: Boolean): Bitmap {
        on = with
        opening++
        return picture()
    }

    private fun picture(): Bitmap {
        composeRule.waitForIdle()
        return composeRule.onRoot().captureToImage().asAndroidBitmap()
    }

    private fun frame(): Float {
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        return demo.shown
    }

    private companion object {
        const val FRAME_MILLIS = 16L

        /** How long a demo may play. */
        const val PLAY_MILLIS = 1_500L
        const val FRAMES = (PLAY_MILLIS / FRAME_MILLIS).toInt()
        const val QUICK_TAPS = 5
        const val QUICK_FRAMES = 4
        const val HALF = 0.5f
    }
}

/** No sticker shows here, so none asks for its file. */
private object NoFiles : FileRepository {
    override fun observe(fileId: Int) = emptyFlow<FileState>()

    override fun observeUpload(fileId: Int) = emptyFlow<FileUpload>()

    override suspend fun download(
        fileId: Int,
        priority: DownloadPriority,
    ) = error("no files here")

    override suspend fun cancelDownload(fileId: Int) = error("no files here")

    override suspend fun cancelShownDownload(fileId: Int) = error("no files here")
}
