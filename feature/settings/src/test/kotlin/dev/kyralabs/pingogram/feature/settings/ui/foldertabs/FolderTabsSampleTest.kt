package dev.kyralabs.pingogram.feature.settings.ui.foldertabs

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.DownloadPriority
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.FileUpload
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import dev.kyralabs.pingogram.core.domain.repository.FolderTabStyle
import dev.kyralabs.pingogram.core.ui.sticker.AnimatedStickers
import dev.kyralabs.pingogram.core.ui.sticker.LocalAnimatedStickers
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.settings.ui.RecompositionCounter
import dev.kyralabs.pingogram.feature.settings.ui.setAnimatorDurationScale
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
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

/** The drawn chat list of the Folder tabs page: what each option changes, its motion, and that it is decorative. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class FolderTabsSampleTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val folders =
        persistentListOf(
            SampleFolder("Work", "Work"),
            SampleFolder("Family", "Favorite"),
            SampleFolder("News", "Channels"),
        )
    private val initial = FolderTabsSampleState(folders = folders)

    private var state by mutableStateOf(initial)
    private var direction by mutableStateOf(LayoutDirection.Ltr)
    private var fontScale by mutableFloatStateOf(1f)
    private var generation by mutableIntStateOf(0)

    private var surface = 0
    private var selectedTab = 0

    @Before
    fun animationsOn() = setAnimatorDurationScale(1f)

    @After
    fun animationsBackOn() = setAnimatorDurationScale(1f)

    @Test
    fun `each tab style draws its own picture`() {
        setSample()

        val pictures = FolderTabStyle.entries.map { show(initial.copy(style = it)) }

        assertEquals(3, pictures.size)
        assertDifferent(pictures[0], pictures[1])
        assertDifferent(pictures[0], pictures[2])
        assertDifferent(pictures[1], pictures[2])
    }

    @Test
    fun `the Edit folders button, at its end of the bar, comes and goes`() {
        setSample()

        val with = show(initial)
        val without = show(initial.copy(editButton = false))

        val changed = changedColumns(with, without)
        assertTrue("nothing changed", changed.isNotEmpty())
        assertTrue("changed at the start: ${changed.first()}", changed.first() > with.width / 2)
    }

    @Test
    fun `tabs at the bottom move the tab bar down`() {
        setSample()

        val atTop = show(initial)
        val atBottom = show(initial.copy(atBottom = true))

        assertDifferent(atTop, atBottom)
        val topRows = selectedTabRows(atTop)
        val bottomRows = selectedTabRows(atBottom)
        assertTrue("no open tab drawn", topRows.isNotEmpty() && bottomRows.isNotEmpty())
        assertTrue("at top: $topRows", topRows.last() < atTop.height / 2)
        assertTrue("at bottom: $bottomRows", bottomRows.first() > atBottom.height / 2)
    }

    @Test
    fun `the unread counters come and go`() {
        setSample()

        assertDifferent(show(initial), show(initial.copy(counters = false)))
    }

    @Test
    fun `an account without folders gets a picture of its own`() {
        setSample()

        assertDifferent(show(initial), show(initial.copy(folders = persistentListOf())))
    }

    @Test
    fun `a change moves once from the old picture to the new one and rests`() {
        setSample()
        val next = initial.copy(atBottom = true, style = FolderTabStyle.IconAndText)
        val old = picture()
        val new = direct(next)
        assertSame(old, direct(initial))
        assertDifferent(old, new)
        composeRule.mainClock.autoAdvance = false

        change { state = next }
        composeRule.mainClock.advanceTimeBy(PART_WAY)
        val between = picture()
        composeRule.mainClock.advanceTimeBy(ENOUGH)
        val rest = picture()
        composeRule.mainClock.advanceTimeBy(ENOUGH)

        assertDifferent(old, between)
        assertDifferent(new, between)
        assertSame(new, rest)
        assertSame(rest, picture())
    }

    @Test
    fun `with reduced motion a change is there at once`() {
        setAnimatorDurationScale(0f)
        setSample()
        val next = initial.copy(atBottom = true, style = FolderTabStyle.IconAndText)
        val new = direct(next)
        direct(initial)
        composeRule.mainClock.autoAdvance = false

        change { state = next }
        // One frame recomposes, the next applies the snap: a spring has not moved anything by then.
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()

        assertSame(new, picture())
    }

    @Test
    fun `while power saving holds stickers still a change is there at once`() {
        stickers = AnimatedStickers(NoFiles, decoder = { null }, still = MutableStateFlow(true))
        val before = initial
        setSample()
        val next = before.copy(atBottom = true, style = FolderTabStyle.IconAndText)
        val new = direct(next)
        direct(before)
        composeRule.mainClock.autoAdvance = false

        change { state = next }
        // One frame recomposes, the next applies the snap: a spring has not moved anything by then.
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()

        assertSame(new, picture())
    }

    @Test
    fun `nothing recomposes while the drawing moves`() {
        setSample()
        val counter = RecompositionCounter()
        composeRule.runOnIdle { counter.start() }
        // The counter knows a scope from the first time it sees it compose, so one change goes by before counting.
        show(initial.copy(atBottom = true))
        show(initial)
        composeRule.runOnIdle { counter.reset() }
        composeRule.mainClock.autoAdvance = false

        change { state = initial.copy(atBottom = true) }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        val ofTheChange = counter.recomposedOwn
        composeRule.runOnIdle { counter.reset() }
        val early = picture()
        composeRule.mainClock.advanceTimeBy(PART_WAY)
        val later = picture()
        composeRule.mainClock.advanceTimeBy(ENOUGH)

        assertTrue("the counter saw nothing: $ofTheChange", ofTheChange.any { "FolderTabsSample" in it })
        assertDifferent(early, later)
        assertEquals(emptyList<String>(), counter.recomposedOwn)
    }

    @Test
    fun `the drawing is decorative, although it names the folders`() {
        setSample()

        val node = composeRule.onNodeWithTag(SAMPLE, useUnmergedTree = true).fetchSemanticsNode()
        // Clipping gives a node its shape; nothing in the drawing may say or do anything.
        val said = node.subtree().flatMap { child -> child.config.map { it.key.name } }.toSet()
        assertTrue("the drawing has semantics: $said", setOf("TestTag", "Shape").containsAll(said))
        composeRule.onNodeWithText("Work", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Work", useUnmergedTree = true).assertDoesNotExist()
        val renamed = persistentListOf(SampleFolder("Play", "Work"), folders[1], folders[2])
        assertDifferent(show(initial), show(initial.copy(folders = renamed)))
    }

    @Test
    fun `the drawing's texts keep their size at twice the font size`() {
        setSample()
        val usual = picture()

        change { fontScale = 2f }
        composeRule.waitForIdle()

        assertSame(usual, picture())
        assertSame(usual, direct(initial))
    }

    @Test
    fun `right to left mirrors where the chats' avatars are`() {
        setSample()
        val leftToRight = picture()

        change { direction = LayoutDirection.Rtl }
        composeRule.waitForIdle()
        val rightToLeft = picture()

        assertDifferent(leftToRight, rightToLeft)
        // The second chat's row holds no badge: at its end there is only the drawing's background.
        assertFalse(isBare(leftToRight, atLeft = true))
        assertTrue(isBare(leftToRight, atLeft = false))
        assertTrue(isBare(rightToLeft, atLeft = true))
        assertFalse(isBare(rightToLeft, atLeft = false))
    }

    private var stickers: AnimatedStickers? = null

    private fun setSample() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                surface = MaterialTheme.colorScheme.surface.toArgb()
                selectedTab = MaterialTheme.colorScheme.secondaryContainer.toArgb()
                val density = Density(LocalDensity.current.density, fontScale)
                CompositionLocalProvider(
                    LocalLayoutDirection provides direction,
                    LocalDensity provides density,
                    LocalAnimatedStickers provides stickers,
                ) {
                    Box(Modifier.width(WIDTH).testTag(SAMPLE)) {
                        key(generation) { FolderTabsSample(state) }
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

    /** The resting picture after the state became [next]. */
    private fun show(next: FolderTabsSampleState): Bitmap {
        change { state = next }
        composeRule.waitForIdle()
        return picture()
    }

    /** The picture of a sample composed anew, directly in [next]. */
    private fun direct(next: FolderTabsSampleState): Bitmap {
        change {
            state = next
            generation++
        }
        composeRule.waitForIdle()
        return picture()
    }

    private fun SemanticsNode.subtree(): List<SemanticsNode> = listOf(this) + children.flatMap { it.subtree() }

    private fun picture(): Bitmap = composeRule.onNodeWithTag(SAMPLE).captureToImage().asAndroidBitmap()

    private fun px(dp: Dp): Int = with(composeRule.density) { dp.roundToPx() }

    private fun assertSame(
        expected: Bitmap,
        actual: Bitmap,
    ) = assertTrue("the pictures differ", expected.sameAs(actual))

    private fun assertDifferent(
        first: Bitmap,
        second: Bitmap,
    ) = assertFalse("the pictures are the same", first.sameAs(second))

    private fun changedColumns(
        first: Bitmap,
        second: Bitmap,
    ): List<Int> =
        (0 until first.width).filter { x ->
            (0 until first.height).any { first.getPixel(x, it) != second.getPixel(x, it) }
        }

    /** The rows that hold the open tab's color, right of the avatars (which may share it). */
    private fun selectedTabRows(picture: Bitmap): List<Int> =
        (0 until picture.height).filter { y ->
            (px(AVATAR_COLUMN) until picture.width).any { picture.getPixel(it, y) == selectedTab }
        }

    /** Whether the outer band of the second chat's row, at the left or the right, is bare inside the outline. */
    private fun isBare(
        picture: Bitmap,
        atLeft: Boolean,
    ): Boolean {
        val outline = px(OUTLINE)
        val columns = if (atLeft) outline until px(BAND) else picture.width - px(BAND) until picture.width - outline
        val rows = px(SECOND_ROW_TOP) until px(SECOND_ROW_BOTTOM)
        return columns.all { x -> rows.all { picture.getPixel(x, it) == surface } }
    }
}

private const val SAMPLE = "sample"
private val WIDTH = 300.dp

/** Past the avatars at the drawing's start. */
private val AVATAR_COLUMN = 48.dp

/** The frame's outline at the drawing's edges. */
private val OUTLINE = 1.dp

/** The second chat's row with the tabs at the top, and the outer band of it that only an avatar reaches. */
private val SECOND_ROW_TOP = 90.dp
private val SECOND_ROW_BOTTOM = 126.dp
private val BAND = 28.dp

private const val PART_WAY = 80L
private const val ENOUGH = 3_000L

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
