package dev.kyralabs.pingogram.feature.chat.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** How far the messages move up for the sheet of one's actions ([SpaceAboveSheet]), in a list 800 pixels high. */
class SpaceAboveSheetTest {
    @Test
    fun `a message that clears the sheet stays where it is`() {
        assertEquals(0f, offset(sheet = 400, top = 300, bottom = 392), 0f)
    }

    @Test
    fun `a message the sheet would cover stands a gap above it`() {
        assertEquals(158f, offset(sheet = 400, top = 450, bottom = 550), 0f)
    }

    @Test
    fun `the pressed line of a message too tall for the room goes to its middle`() {
        // The middle of 100 to 392.
        assertEquals(500f - 246f, offset(sheet = 400, top = 120, bottom = 780, pressed = 500), 0f)
    }

    @Test
    fun `a tall message pressed near its top or its end leaves no room unused beside it`() {
        assertEquals("its top below the bars", 50f, offset(sheet = 400, top = 150, bottom = 700, pressed = 160), 0f)
        assertEquals("its end above the sheet", 308f, offset(sheet = 400, top = 150, bottom = 700, pressed = 690), 0f)
    }

    @Test
    fun `the end of the list never shows above the sheet`() {
        assertEquals(400f, offset(sheet = 400, top = -900, bottom = 1_500, pressed = 790), 0f)
    }

    @Test
    fun `once the sheet leaves less than a line, the messages stay where they were with one`() {
        // The pressed line, the message's first, right below the bars.
        val atOneLine = offset(sheet = 128, top = 450, bottom = 550)

        assertEquals(350f, atOneLine, 0f)
        assertEquals(atOneLine, offset(sheet = 127, top = 450, bottom = 550), 0f)
        assertEquals(atOneLine, offset(sheet = 0, top = 450, bottom = 550), 0f)
    }

    @Test
    fun `wherever the sheet goes, the messages move no further than it does`() {
        for (top in -1_200..700 step 50) {
            for (height in listOf(20, 100, 280, 292, 600, 2_000)) {
                for (pressed in listOf(0, height / 3, height)) {
                    val offsets = (LIST downTo 0).map { offset(it, top, top + height, top + pressed) }
                    val steps = offsets.zipWithNext { before, after -> abs(after - before) }
                    assertEquals("With the sheet away", 0f, offsets.first(), 0f)
                    assertTrue("$top $height $pressed: ${steps.max()}", steps.max() <= 1.001f)
                }
            }
        }
    }

    private fun offset(
        sheet: Int,
        top: Int,
        bottom: Int,
        pressed: Int = top,
    ): Float =
        SpaceAboveSheet(sheet.toFloat(), barsBottom = 100f, listBottom = LIST.toFloat(), gap = 8f, line = 20f)
            .offsetOf(top.toFloat(), bottom.toFloat(), pressed.toFloat())

    private companion object {
        const val LIST = 800
    }
}
