package dev.kyralabs.pingogram.feature.chat.ui.content

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A photo, video or GIF in a bubble keeps its own shape at the width the bubble really gives it, which on a phone is
 * less than `mediaMaxWidth`.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = SHAPE_WINDOW)
internal class BubbleMediaShapeTest(
    private val conversation: Int,
    private val kind: ShapeKind,
    private val shape: MediaShape,
    private val caption: String,
) {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `media is as tall as its shape at the width the bubble gives it`() {
        composeRule.showRow(shapeBubble(kind.content(shape), caption), conversation.dp)

        val expected = shapeAt(bubbleMediaWidth(conversation), shape.width, shape.height)
        assertShape(expected, composeRule.mediaSizes(R.string.content_open).single())
    }

    companion object {
        private val Shapes =
            listOf(
                SQUARE,
                WIDESCREEN,
                MediaShape("9:16", 720, 1280),
                MediaShape("very wide", 4000, 400),
                MediaShape("very tall", 400, 4000),
            )

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} dp, {1}, {2}, caption [{3}]")
        fun cases(): List<Array<Any>> =
            listOf(360, 384, 411).flatMap { width ->
                ShapeKind.entries.flatMap { kind ->
                    Shapes.flatMap { shape ->
                        listOf("", "The pier at dawn").map { arrayOf(width, kind, shape, it) }
                    }
                }
            }
    }
}
