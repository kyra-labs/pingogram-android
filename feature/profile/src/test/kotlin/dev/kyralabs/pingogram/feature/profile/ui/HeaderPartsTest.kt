package dev.kyralabs.pingogram.feature.profile.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Where a bar has its picture, name and status ([HeaderParts]), and how far the picture can be pulled from there. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h900dp-mdpi")
class HeaderPartsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val parts = HeaderParts(pull = null).apply { page = IntSize(WIDTH, 900) }
    private var isLifted by mutableStateOf(false)

    @Test
    fun `the picture goes down until it is as wide as the page`() {
        showBar()

        // Its lower edge is 64 + 120 px down, and a square as wide as the page ends 400 px down.
        assertEquals(HeaderPictureRoom(way = 216, width = WIDTH, top = 64), room())
        assertEquals(IntSize(PICTURE, PICTURE), parts.pictureRest.size)
        assertEquals(140, parts.pictureRest.left)
        assertEquals(-BAR + 64, parts.pictureRest.fromBottom)
        assertEquals(-BAR + 200, parts.nameRest.fromBottom)
        assertEquals(-BAR + 250, parts.statusRest.fromBottom)
    }

    @Test
    fun `a bar that still has a pixel or two to grow is measured as it will be`() {
        showBar(collapsedBy = 2)

        assertEquals(HeaderPictureRoom(way = 216, width = WIDTH, top = 64), room(collapsedBy = 2))
    }

    @Test
    fun `a picture that would take more than 60 percent of the height has no room`() {
        showBar()

        parts.page = IntSize(WIDTH, 667)
        assertEquals(216, room()?.way)
        parts.page = IntSize(WIDTH, 666)
        assertNull(room())
    }

    @Test
    fun `nor has one that would push the name or the status out of the page`() {
        showBar(under = 138)

        parts.page = IntSize(WIDTH, 676)
        assertEquals(216, room()?.way)
        parts.page = IntSize(WIDTH, 675)
        assertNull(room())
    }

    @Test
    fun `without a bar, or with a part missing, there is none`() {
        assertNull(room())

        showBar(withStatus = false)
        assertNull(room())
    }

    @Test
    fun `lifted, the bar keeps the room each part took`() {
        showBar()
        room()
        val rest = sizes

        isLifted = true
        composeRule.onNodeWithTag(PICTURE_TAG).assertDoesNotExist()

        assertEquals(listOf(IntSize(PICTURE, PICTURE), IntSize(180, 44), IntSize(90, 40)), rest)
        assertEquals(rest, sizes)
    }

    @Test
    fun `another height of the name or the status, or another page, is not as measured`() {
        showBar()
        room()
        val name = Part(IntSize(180, 44))
        val status = Part(IntSize(90, 40))

        assertTrue(parts.isAsMeasured(name, status))
        assertTrue(parts.isAsMeasured(Part(IntSize(200, 44)), status))
        assertFalse(parts.isAsMeasured(Part(IntSize(180, 88)), status))
        assertFalse(parts.isAsMeasured(name, Part(IntSize(90, 41))))
        parts.page = IntSize(WIDTH, 800)
        assertFalse(parts.isAsMeasured(name, status))
    }

    private var sizes = emptyList<IntSize>()

    private fun room(collapsedBy: Int = 0) = composeRule.runOnIdle { parts.measureRoom(collapsedBy) }

    /**
     * A bar on the page's top edge, [collapsedBy] pixels short of its full height, which moves its parts up as
     * Material's does, and with [under] pixels more under them.
     */
    private fun showBar(
        collapsedBy: Int = 0,
        under: Int = 0,
        withStatus: Boolean = true,
    ) {
        composeRule.setContent {
            Layout(
                content = {
                    Resting(parts.pictureRest, isLifted) { Box(Modifier.size(PICTURE.dp).testTag(PICTURE_TAG)) }
                    Resting(parts.nameRest, isLifted) { Box(Modifier.size(180.dp, 44.dp)) }
                    if (withStatus) Resting(parts.statusRest, isLifted) { Box(Modifier.size(90.dp, 40.dp)) }
                },
                modifier = Modifier.onPlaced { parts.bar = it },
            ) { measurables, _ ->
                val placeables = measurables.map { it.measure(Constraints()) }
                sizes = placeables.map { IntSize(it.width, it.height) }
                layout(WIDTH, BAR - collapsedBy + under) {
                    placeables.zip(TOPS) { part, top -> part.place((WIDTH - part.width) / 2, top - collapsedBy) }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private class Part(
        size: IntSize,
    ) : Placeable() {
        init {
            measuredSize = size
        }

        override fun get(alignmentLine: AlignmentLine): Int = 0

        override fun placeAt(
            position: IntOffset,
            zIndex: Float,
            layerBlock: (GraphicsLayerScope.() -> Unit)?,
        ) = Unit
    }

    private companion object {
        const val WIDTH = 400
        const val PICTURE = 120
        const val BAR = 322
        const val PICTURE_TAG = "picture"

        /** How far down a bar at its full height has the picture, the name and the status. */
        val TOPS = listOf(64, 200, 250)
    }
}
