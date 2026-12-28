package dev.kyralabs.pingogram.feature.settings.ui.privacyscreen

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.activity.ComponentActivity
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.DownloadPriority
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.FileUpload
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import dev.kyralabs.pingogram.core.ui.sticker.AnimatedStickers
import dev.kyralabs.pingogram.core.ui.sticker.LocalAnimatedStickers
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.theme.chatStyle
import dev.kyralabs.pingogram.core.ui.theme.pingogramColors
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.settings.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.settings.ui.RecompositionCounter
import dev.kyralabs.pingogram.feature.settings.ui.setAnimatorDurationScale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.max
import kotlin.math.sqrt

/**
 * The two sample messages of the Privacy screen page: covered while it is on, shown and covered again by a tap, and
 * how the cover moves. From Android 12 the cover is a blur; the tests at [SDK_TONAL] draw the tonal fill before it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PrivacyScreenSamplesTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var covered by mutableStateOf(true)
    private var stickers: AnimatedStickers? = null

    /** Null shows the samples; else the reference in their place, blurred to this share of the full strength. */
    private var reference by mutableStateOf<Float?>(null)
    private var textScale = 0f
    private var container = 0
    private var textColors = emptySet<Int>()

    @Before
    fun animationsOn() = setAnimatorDurationScale(1f)

    @After
    fun animationsBackOn() = setAnimatorDurationScale(1f)

    @Test
    fun `covered samples draw differently from uncovered ones`() = assertCoverShows()

    @Test
    @Config(sdk = [SDK_TONAL])
    fun `before Android 12 covered samples draw differently from uncovered ones`() = assertCoverShows()

    @Test
    fun `a covered sample is no more readable than under the full blur`() = assertBlurredInFull()

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun `at 200 percent font scale the blur grows with the sample's text`() {
        assertBlurredInFull()
        assertTrue("the text did not grow: $textScale", textScale > 1f)
    }

    @Test
    fun `a tap shows the first sample alone and another covers it again`() = assertTapShows(first = true)

    @Test
    fun `a tap shows the second sample alone and another covers it again`() = assertTapShows(first = false)

    @Test
    @Config(sdk = [SDK_TONAL])
    fun `before Android 12 a tap shows the first sample alone and another covers it again`() =
        assertTapShows(first = true)

    @Test
    @Config(sdk = [SDK_TONAL])
    fun `before Android 12 a tap shows the second sample alone and another covers it again`() =
        assertTapShows(first = false)

    @Test
    fun `each sample is shown on its own`() {
        setSamples()
        val none = picture()

        tap(first = true)
        val first = picture()
        tap(first = false)
        val both = picture()
        tap(first = true)
        val second = picture()

        assertDifferent(none, first)
        assertDifferent(first, both)
        assertDifferent(both, second)
        assertDifferent(first, second)
        assertSame(show(covered = false), both)
    }

    @Test
    fun `while not covered a tap changes nothing`() {
        covered = false
        setSamples()
        val uncovered = picture()

        tap(first = true)
        assertSame(uncovered, picture())
        tap(first = false)
        assertSame(uncovered, picture())
    }

    @Test
    fun `while not covered a tap on a sample gives no press feedback`() {
        covered = false
        val presses = PressCount()
        setSamples { samples -> CompositionLocalProvider(LocalIndication provides presses, content = samples) }

        tap(first = true)
        tap(first = false)
        assertEquals("a sample answered a tap while the setting is off", 0, presses.count)

        show(covered = true)
        tap(first = true)
        tap(first = false)
        assertEquals("the measure sees no press", 2, presses.count)
    }

    @Test
    @Config(sdk = [SDK_TONAL])
    fun `before Android 12 the text shows through a fading cover and none of it under a whole one`() {
        // Corners cut this deep leave the ends of each line outside the cover: text drawn under it would show there.
        setSamples { samples ->
            val cut = CutCornerShape(percent = 50)
            MaterialTheme(shapes = MaterialTheme.shapes.copy(small = cut, extraSmall = cut), content = samples)
        }
        assertEquals("text under a whole cover", 0, picture().textPixels())
        val uncovered = show(covered = false)
        assertTrue("the measure finds no text", uncovered.textPixels() > 0)
        referencePicture(strength = 0f)
        val text = textBounds()
        change { reference = null }
        composeRule.waitForIdle()
        // The middle of the first line, clear of the cut corners.
        text.inset(text.height(), 0)
        composeRule.mainClock.autoAdvance = false

        change { covered = true }
        composeRule.mainClock.advanceTimeBy(PART_WAY)
        val between = picture().crop(text)
        composeRule.mainClock.advanceTimeBy(ENOUGH)
        val whole = picture()

        assertEquals("no fill over the text yet", 0, between.textPixels())
        assertTrue("the text is gone before the cover is whole", between.colors() > 1)
        assertEquals("the cover is not one fill", 1, whole.crop(text).colors())
        assertEquals("text under a whole cover", 0, whole.textPixels())
    }

    @Test
    fun `turning the cover off and on again covers a shown sample anew`() {
        setSamples()
        val fullyCovered = picture()
        tap(first = true)
        assertDifferent(fullyCovered, picture())

        show(covered = false)

        assertSame(fullyCovered, show(covered = true))
    }

    @Test
    fun `the cover fades from one picture to the other`() {
        setSamples()
        val old = picture()
        val new = show(covered = false)
        show(covered = true)
        composeRule.mainClock.autoAdvance = false

        change { covered = false }
        composeRule.mainClock.advanceTimeBy(PART_WAY)
        val between = picture()
        composeRule.mainClock.advanceTimeBy(ENOUGH)

        assertDifferent(old, between)
        assertDifferent(new, between)
        assertSame(new, picture())
    }

    @Test
    fun `with reduced motion a change is there at once`() {
        setAnimatorDurationScale(0f)
        assertAtOnce()
    }

    @Test
    fun `while power saving holds stickers still a change is there at once`() {
        stickers = AnimatedStickers(NoFiles, decoder = { null }, still = MutableStateFlow(true))
        assertAtOnce()
    }

    @Test
    fun `nothing recomposes while the cover fades`() {
        setSamples()
        val counter = RecompositionCounter()
        composeRule.runOnIdle { counter.start() }
        // The counter knows a scope from the first time it sees it compose, so one change goes by before counting.
        show(covered = false)
        show(covered = true)
        composeRule.runOnIdle { counter.reset() }
        composeRule.mainClock.autoAdvance = false

        change { covered = false }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        val ofTheChange = counter.recomposedOwn
        composeRule.runOnIdle { counter.reset() }
        val early = picture()
        composeRule.mainClock.advanceTimeBy(PART_WAY)
        val later = picture()
        composeRule.mainClock.advanceTimeBy(ENOUGH)

        assertTrue("the counter saw nothing: $ofTheChange", ofTheChange.any { "PrivacyScreenSamples" in it })
        assertDifferent(early, later)
        assertEquals(emptyList<String>(), counter.recomposedOwn)
    }

    private fun assertCoverShows() {
        setSamples()
        val withCover = picture()

        assertDifferent(withCover, show(covered = false))
    }

    /**
     * Holds the first sample's cover against a reference blurred here, laid out as the sample is, by how far the
     * strongest pixel of the text's area stands out from the bubble.
     */
    private fun assertBlurredInFull() {
        setSamples()
        val covered = picture()
        val uncovered = show(covered = false)
        val sharp = referencePicture(strength = 0f)
        val text = textBounds()
        // Without any blur the two are the same pixel for pixel, so the area below is the sample's text.
        assertSame(sharp.crop(text), uncovered.crop(text))

        val full = referencePicture(strength = 1f).crop(text).contrast()
        val half = referencePicture(strength = 0.5f).crop(text).contrast()
        val quarter = referencePicture(strength = 0.25f).crop(text).contrast()
        val sample = covered.crop(text).contrast()

        val measured = "sample $sample, full $full, half $half, quarter $quarter"
        assertTrue("the measure does not tell blurs apart: $measured", full > 0f && half > full * TOLERANCE)
        assertTrue("the measure does not tell blurs apart: $measured", quarter > half * TOLERANCE)
        assertTrue("the cover is weaker than the full blur: $measured", sample <= full * TOLERANCE)
    }

    private fun referencePicture(strength: Float): Bitmap {
        change { reference = strength }
        composeRule.waitForIdle()
        return picture()
    }

    /** Where the reference's text lies in a picture. */
    private fun textBounds(): Rect {
        val frame = composeRule.onNodeWithTag(SAMPLES).fetchSemanticsNode().boundsInRoot
        val text = composeRule.onNodeWithTag(REFERENCE_TEXT).fetchSemanticsNode().boundsInRoot
        val bounds = text.translate(-frame.left, -frame.top)
        return Rect(
            bounds.left.toInt(),
            bounds.top.toInt(),
            bounds.right.toInt(),
            bounds.bottom.toInt(),
        )
    }

    private fun Bitmap.crop(area: Rect): Bitmap =
        Bitmap.createBitmap(this, area.left, area.top, area.width(), area.height())

    private fun Bitmap.pixels(): IntArray =
        IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

    /** How many pixels have exactly a sample's text color, the incoming or the outgoing one. */
    private fun Bitmap.textPixels(): Int = pixels().count { it in textColors }

    private fun Bitmap.colors(): Int = pixels().distinct().size

    /** The largest distance of any pixel's color from the bubble's: low where nothing of a text can be made out. */
    private fun Bitmap.contrast(): Float =
        pixels().maxOf { pixel ->
            val squares =
                CHANNEL_SHIFTS.sumOf { shift ->
                    val difference = (pixel shr shift and CHANNEL) - (container shr shift and CHANNEL)
                    difference * difference
                }
            sqrt(squares.toFloat())
        }

    /**
     * The first sample's text in its bubble's place, colors and style, blurred by [strength] of what the cover owes
     * it: [FULL_BLUR], grown with the text's size and never less.
     */
    @Composable
    private fun ReferenceSample(strength: Float) {
        val colors = MaterialTheme.pingogramColors.incomingBubble
        val style = MaterialTheme.chatStyle.messageText
        val drawn = with(LocalDensity.current) { style.fontSize.toDp() }
        textScale = max(1f, drawn.value / MaterialTheme.typography.bodyLarge.fontSize.value)
        container = colors.container.toArgb()
        val radius = FULL_BLUR * textScale * strength
        Column(Modifier.fillMaxWidth().padding(MaterialTheme.spacing.medium)) {
            Box(
                Modifier
                    .widthIn(max = MaterialTheme.sizes.bubbleMaxWidth)
                    .background(colors.container)
                    .padding(horizontal = MaterialTheme.spacing.medium, vertical = MaterialTheme.spacing.small),
            ) {
                Text(
                    text = stringResource(R.string.settings_chat_sample_first),
                    modifier =
                        Modifier.testTag(REFERENCE_TEXT).graphicsLayer {
                            val blur = radius.toPx()
                            if (blur > 0f) {
                                renderEffect = BlurEffect(blur, blur, TileMode.Decal)
                                clip = true
                            }
                        },
                    color = colors.content,
                    style = style.userContent,
                )
            }
        }
    }

    private fun assertTapShows(first: Boolean) {
        setSamples()
        val fullyCovered = picture()
        val uncovered = show(covered = false)
        assertSame(fullyCovered, show(covered = true))

        tap(first)
        val shown = picture()

        assertDifferent(fullyCovered, shown)
        assertDifferent(uncovered, shown)
        tap(first)
        assertSame(fullyCovered, picture())
    }

    private fun assertAtOnce() {
        setSamples()
        val old = picture()
        val new = show(covered = false)
        show(covered = true)
        assertDifferent(old, new)
        composeRule.mainClock.autoAdvance = false

        change { covered = false }
        // One frame recomposes, the next applies the snap: a spring has not moved anything by then.
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()

        assertSame(new, picture())
    }

    /** The samples, or the reference in their place, inside what [around] puts them in. */
    private fun setSamples(around: @Composable (@Composable () -> Unit) -> Unit = { it() }) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAnimatedStickers provides stickers) {
                PingogramTheme(dynamicColor = false) {
                    val bubbles = MaterialTheme.pingogramColors
                    textColors =
                        setOf(bubbles.incomingBubble.content.toArgb(), bubbles.outgoingBubble.content.toArgb())
                    WithoutRipple {
                        around {
                            Box(Modifier.width(WIDTH).testTag(SAMPLES)) {
                                val strength = reference
                                if (strength == null) {
                                    PrivacyScreenSamples(covered)
                                } else {
                                    ReferenceSample(strength)
                                }
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    /** Writes state and tells Compose at once, so the next frame recomposes even with the clock stopped. */
    private fun change(write: () -> Unit) =
        composeRule.runOnIdle {
            write()
            Snapshot.sendApplyNotifications()
        }

    /** The resting picture after the cover became [covered]. */
    private fun show(covered: Boolean): Bitmap {
        change { this.covered = covered }
        composeRule.waitForIdle()
        return picture()
    }

    /** Taps into the first sample, at the upper start, or the second, at the lower end; the samples have no nodes. */
    private fun tap(first: Boolean) {
        composeRule.onNodeWithTag(SAMPLES).performTouchInput {
            val x = INTO_X.toPx()
            val y = INTO_Y.toPx()
            click(if (first) Offset(x, y) else Offset(width - x, height - y))
        }
        composeRule.waitForIdle()
    }

    private fun picture(): Bitmap = composeRule.onNodeWithTag(SAMPLES).captureToImage().asAndroidBitmap()

    private fun assertSame(
        expected: Bitmap,
        actual: Bitmap,
    ) = assertTrue("the pictures differ", expected.sameAs(actual))

    private fun assertDifferent(
        first: Bitmap,
        second: Bitmap,
    ) = assertFalse("the pictures are the same", first.sameAs(second))
}

private const val SAMPLES = "samples"
private const val REFERENCE_TEXT = "reference text"

/** The least blur a covered message's text may have, written out so that lowering the token fails here too. */
private val FULL_BLUR = 16.dp

/** How far the cover's measure may lie above the reference's, for the rounded corners and rounding in drawing. */
private const val TOLERANCE = 1.05f
private val CHANNEL_SHIFTS = listOf(16, 8, 0)
private const val CHANNEL = 0xFF
private val WIDTH = 300.dp
private val INTO_X = 40.dp
private val INTO_Y = 36.dp

/** The last Android without `RenderEffect`, where the cover is a fill. */
private const val SDK_TONAL = 30

private const val PART_WAY = 80L
private const val ENOUGH = 3_000L

/** Counts the presses that the samples' clickables show, in place of the theme's ripple. */
private class PressCount : IndicationNodeFactory {
    var count = 0

    override fun create(interactionSource: InteractionSource): DelegatableNode =
        object : Modifier.Node() {
            override fun onAttach() {
                coroutineScope.launch {
                    interactionSource.interactions.collect { if (it is PressInteraction.Press) count++ }
                }
            }
        }

    override fun equals(other: Any?) = other === this

    override fun hashCode() = System.identityHashCode(this)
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
