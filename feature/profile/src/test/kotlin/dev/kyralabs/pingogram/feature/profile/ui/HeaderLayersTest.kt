package dev.kyralabs.pingogram.feature.profile.ui

import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.percentOffset
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.profile.ui.HeaderPullPage.Companion.BARELY
import dev.kyralabs.pingogram.feature.profile.ui.preview.ProfilePreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.random.Random

/**
 * The change of a header's picture, name and status from the bar to the layer behind it and back ([HeaderLayers]): not
 * a pixel of it shows, a screen reader finds each of them once and stays where it was, and all of them fit while
 * pulled.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class HeaderLayersTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val pictures = HeaderPictures { _, side -> noise(side) }

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `the change to the layer and back shows nowhere`() = assertUnseen(page())

    @Test
    fun `it shows nowhere on a profile color with a pattern`() =
        assertUnseen(page(header(LONG_NAME).copy(profileColor = 5, backgroundEmojiId = PATTERN_EMOJI)))

    @Test
    fun `it shows nowhere in the dark`() = assertUnseen(page(variant = ScreenshotVariant.Dark))

    @Test
    fun `it shows nowhere right to left`() = assertUnseen(page(header(LONG_NAME), ScreenshotVariant.Rtl))

    @Test
    @Config(fontScale = 2f)
    fun `it shows nowhere at 200 percent font`() = assertUnseen(page(header(LONG_NAME)))

    @Test
    @Config(qualifiers = EXPANDED)
    fun `it shows nowhere in the pane beside a chat`() = assertUnseen(page(header(LONG_NAME), width = PANE))

    @Test
    fun `the pulled picture takes the taps beside the bar's buttons, and they their own`() {
        val page = page()
        page.show()
        page.pullTo(1f)

        composeRule.onNode(isPicture).performTouchInput { click() }
        composeRule.onNode(isPicture).performTouchInput { click(percentOffset(0.5f, BESIDE_BUTTONS)) }
        composeRule.onNodeWithContentDescription("Back").performTouchInput { click() }

        assertEquals(listOf(1L, 1L, null), page.taps)
    }

    @Test
    fun `beside a picture on its way a tap on the bar opens nothing`() {
        val page = page()
        page.show()
        page.pullTo(0.1f)

        composeRule.onNodeWithTag(HeaderPullPage.PAGE).performTouchInput { click(topCenter + Offset(0f, 1f)) }

        assertTrue(page.pull.isLifted)
        assertEquals(emptyList<Long?>(), page.taps)
    }

    @Test
    fun `a screen reader finds one heading and one picture, and stays on them`() {
        val page = page(header(LONG_NAME))
        page.show()
        val heading = only(isHeading())
        val picture = only(isPicture)
        startScreenReader()
        val order = readingOrder(picture)
        assertTrue("$order", order[picture.id] == heading.id)

        for (node in listOf(picture, heading)) {
            focus(node)
            page.drag(BARELY)
            assertReads(heading, picture, focused = node)
            assertEquals(order, readingOrder(node))
            page.drag(page.pull.way.toFloat())
            assertReads(heading, picture, focused = node)
            assertEquals(order, readingOrder(node))
            page.drag(-page.pull.way - 1f)
            assertFalse(page.pull.isLifted)
            assertReads(heading, picture, focused = node)
        }
    }

    @Test
    fun `pulled open a long name, the labels and the status fit`() = assertFits(page(header(LONG_NAME)))

    @Test
    @Config(fontScale = 2f)
    fun `at 200 percent font they fit as well`() = assertFits(page(header(LONG_NAME)))

    @Test
    @Config(qualifiers = EXPANDED)
    fun `they fit in the pane beside a chat`() = assertFits(page(header(LONG_NAME), width = PANE))

    @Test
    @Config(qualifiers = EXPANDED, fontScale = 2f)
    fun `they fit in the pane beside a chat at 200 percent font`() = assertFits(page(header(LONG_NAME), width = PANE))

    @Test
    @Config(qualifiers = LANDSCAPE)
    fun `in landscape the picture stays`() = assertStays(page(header(LONG_NAME)))

    @Test
    @Config(qualifiers = LANDSCAPE, fontScale = 2f)
    fun `in landscape at 200 percent font it stays as well`() = assertStays(page(header(LONG_NAME)))

    @Test
    @Config(qualifiers = LOW_PANE, fontScale = 2f)
    fun `where the name would not fit under it the picture stays`() = assertStays(page(header(LONG_NAME), width = PANE))

    private fun assertUnseen(page: HeaderPullPage) {
        page.show()
        val rest = page.picture()
        // Whatever the change loads anew would be missing now.
        pictures.forget()

        val lifted = page.framesOfDrag(BARELY)
        assertTrue(page.pull.isLifted)
        lifted.forEachIndexed { frame, picture -> assertSame("lifted, frame $frame", rest, picture) }

        page.drag(page.pull.way.toFloat())
        assertFalse(rest.sameAs(page.picture()))
        page.drag(-page.pull.way.toFloat())
        assertTrue(page.pull.isLifted)
        assertSame("on its way back", rest, page.picture())

        val dropped = page.framesOfDrag(-1f)
        assertFalse(page.pull.isLifted)
        dropped.forEachIndexed { frame, picture -> assertSame("back at rest, frame $frame", rest, picture) }
    }

    private fun assertSame(
        state: String,
        expected: Bitmap,
        actual: Bitmap,
    ) {
        if (expected.sameAs(actual)) return
        val off =
            (0 until expected.height).flatMap { y ->
                (0 until expected.width).filter { expected.getPixel(it, y) != actual.getPixel(it, y) }.map { it to y }
            }
        val (columns, rows) = off.map { it.first } to off.map { it.second }
        val where = "x ${columns.min()}..${columns.max()}, y ${rows.min()}..${rows.max()}"
        throw AssertionError("$state: ${off.size} pixels differ, $where")
    }

    /** The same at rest and as wide as the page: every text whole, at the same size, and in its place. */
    private fun assertFits(page: HeaderPullPage) {
        page.show()
        val rest = assertInPlace()

        page.pullTo(1f)

        val frame = frame()
        assertEquals(Rect(frame.topLeft, Size(frame.width, frame.width)), only(isPicture).boundsInRoot)
        assertEquals(rest.map { it.size }, assertInPlace().map { it.size })
    }

    private fun assertStays(page: HeaderPullPage) {
        page.show()
        assertInPlace()
        val rest = page.picture()

        page.drag(PULLED)

        assertFalse(page.pull.isLifted)
        assertSame("pulled", rest, page.picture())
    }

    /** The name under the picture, then the status and the labels in a row, all on the page; returns where they are. */
    private fun assertInPlace(): List<Rect> {
        val texts = listOf(LONG_NAME, STATUS, PREMIUM, SCAM).map { bounds(it) }
        val (name, status) = texts
        val frame = frame()
        texts.forEach { assertEquals("$it on $frame", it, it.intersect(frame)) }
        assertTrue("$texts", only(isPicture).boundsInRoot.bottom <= name.top && name.bottom <= status.top)
        assertTrue("$texts", texts.drop(1).zipWithNext().all { (left, right) -> left.right <= right.left })
        return texts
    }

    private fun frame(): Rect = composeRule.onNodeWithTag(HeaderPullPage.PAGE).fetchSemanticsNode().boundsInRoot

    private fun page(
        header: ProfileHeader = header(),
        variant: ScreenshotVariant = ScreenshotVariant.Light,
        width: Dp = Dp.Infinity,
    ): HeaderPullPage {
        pictures.small.complete(Unit)
        pictures.big.complete(Unit)
        return HeaderPullPage(composeRule, header, variant, width)
    }

    private fun header(name: String = "Ada Lovelace") =
        ProfilePreviewData.content.header.copy(
            name = UiText.Plain(name),
            photo = pictures.photo.copy(id = 1),
            isVerified = true,
            isPremium = true,
            warning = ProfileWarning.Scam,
        )

    /** A color of its own for each pixel, so a picture that is a pixel off, or drawn at another size, differs. */
    private fun noise(side: Int): Bitmap {
        val random = Random(side)
        val colors = IntArray(side * side) { Color.BLACK or random.nextInt() }
        return Bitmap.createBitmap(colors, side, side, Bitmap.Config.ARGB_8888)
    }

    private fun bounds(text: String): Rect =
        composeRule
            .onNode(hasText(text), useUnmergedTree = true)
            .fetchSemanticsNode()
            .let { Rect(it.positionInRoot, it.size.toSize()) }

    /** The one node that [matcher] finds, in what a screen reader sees and in all there is. */
    private fun only(matcher: SemanticsMatcher): SemanticsNode {
        composeRule.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().let { assertEquals(1, it.size) }
        return composeRule.onNode(matcher).fetchSemanticsNode()
    }

    private fun assertReads(
        heading: SemanticsNode,
        picture: SemanticsNode,
        focused: SemanticsNode,
    ) {
        assertEquals(heading.id, only(isHeading()).id)
        assertEquals(picture.id, only(isPicture).id)
        val info = composeRule.runOnUiThread { provider(focused).createAccessibilityNodeInfo(focused.id) }
        assertTrue(info!!.isAccessibilityFocused)
    }

    /** What a screen reader goes to from each element with a next one, by id. */
    private fun readingOrder(any: SemanticsNode): Map<Int, Int> =
        composeRule.runOnUiThread {
            val nodes = composeRule.onAllNodes(SemanticsMatcher("any") { true }).fetchSemanticsNodes()
            nodes
                .mapNotNull { node ->
                    val info = provider(any).createAccessibilityNodeInfo(node.id)
                    provider(any).addExtraDataToAccessibilityNodeInfo(node.id, info, TRAVERSAL_BEFORE, null)
                    info
                        ?.extras
                        ?.getInt(TRAVERSAL_BEFORE, -1)
                        ?.takeIf { it != -1 }
                        ?.let { node.id to it }
                }.toMap()
        }

    /** Compose answers for a screen reader's focus and order only with a service running. */
    private fun startScreenReader() {
        val manager = composeRule.activity.getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setEnabledAccessibilityServiceList(listOf(AccessibilityServiceInfo()))
        shadowOf(manager).setEnabled(true)
        shadowOf(manager).setTouchExplorationEnabled(true)
    }

    /** What TalkBack does as the user swipes to an element. */
    private fun focus(node: SemanticsNode) {
        val action = AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS
        assertTrue(composeRule.runOnUiThread { provider(node).performAction(node.id, action, null) })
    }

    private fun provider(node: SemanticsNode): AccessibilityNodeProvider =
        (node.root as ViewRootForTest).view.accessibilityNodeProvider

    private companion object {
        const val LONG_NAME = "Wilhelmina Featherstonehaugh-Cholmondeley"
        const val STATUS = "online"
        const val PREMIUM = "Premium"
        const val SCAM = "Scam"
        const val LANDSCAPE = "w891dp-h411dp-land-xxhdpi"
        const val PULLED = 600f

        /** How far down the wide picture the middle of the bar's top row is. */
        const val BESIDE_BUTTONS = 0.08f

        /** A window whose pane has room for the picture, but not for a long name at 200% font under it. */
        const val LOW_PANE = "w1000dp-h690dp-xhdpi"

        /** Where Compose tells tests the next element of a screen reader's order. */
        const val TRAVERSAL_BEFORE = "android.view.accessibility.extra.EXTRA_DATA_TEST_TRAVERSALBEFORE_VAL"

        /** The info page's pane beside a chat. */
        val PANE = 412.dp

        val isPicture = hasContentDescription("Profile photo of", substring = true)
    }
}
