package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.activity.ComponentActivity
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.theme.chatStyle
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The privacy screen's cover is cut to a theme shape that never turns one line of text into a pill (FR-X25). */
@RunWith(RobolectricTestRunner::class)
class PrivacyCoverShapeTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `cuts text to the small shape, and one line of it to the extra small shape`() {
        val theme = measure()

        val cover = theme.textCover

        assertEquals(theme.shapes.small, cover.shape)
        assertEquals(theme.shapes.extraSmall, cover.lineShape)
    }

    @Test
    fun `keeps a covered thing's own shape at every height`() {
        val theme = measure { MaterialTheme.shapes.medium }

        val cover = theme.textCover

        assertEquals(theme.shapes.medium, theme.shapeAt(theme.messageLine))
        assertEquals(theme.shapes.medium, cover.shapeFor(Size(WIDTH, TALL), theme.density))
    }

    @Test
    fun `cuts a cover one line of message text high to the extra small shape`() {
        val theme = measure()

        assertEquals(theme.shapes.extraSmall, theme.shapeAt(theme.messageLine))
    }

    @Test
    fun `cuts a cover one line of a rich title high to the extra small shape`() {
        val theme = measure()

        assertEquals(theme.shapes.extraSmall, theme.shapeAt(theme.titleLine))
    }

    @Test
    fun `cuts a cover two lines of message text high to the small shape`() {
        val theme = measure()

        assertEquals(theme.shapes.small, theme.shapeAt(theme.messageLine * 2))
    }

    @Test
    fun `changes to the small shape at four of its corner radii`() {
        val theme = measure()
        val small = theme.shapes.small
        val corner = small.topStart.toPx(Size(WIDTH, TALL), theme.density)

        assertEquals(theme.shapes.small, theme.shapeAt(corner * 4))
        assertEquals(theme.shapes.extraSmall, theme.shapeAt(corner * 4 - 1))
    }

    @Test
    fun `has no cover while the message is not hidden`() {
        var cover: PrivacyCover? = null

        setContent(hidden = false) { cover = currentPrivacyCover(MaterialTheme.chatStyle.messageText) }

        assertNull(cover)
    }

    /** The message text's cover, cut to [shape], and what it is measured against, in the app's theme. */
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    private fun measure(shape: @Composable () -> Shape? = { null }): Measured {
        lateinit var measured: Measured
        setContent {
            val message: TextStyle = MaterialTheme.chatStyle.messageText
            val density = LocalDensity.current
            measured =
                Measured(
                    textCover = checkNotNull(currentPrivacyCover(message, shape())),
                    shapes = MaterialTheme.shapes,
                    density = density,
                    messageLine = with(density) { message.lineHeight.toPx() },
                    titleLine =
                        with(density) {
                            MaterialTheme.typography.titleLargeEmphasized.lineHeight
                                .toPx()
                        },
                )
        }
        return measured
    }

    private fun setContent(
        hidden: Boolean = true,
        content: @Composable () -> Unit,
    ) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalPrivacyHidden provides hidden, content = content)
            }
        }
        composeRule.waitForIdle()
    }

    /** What [measure] read from the theme and the cover. */
    private class Measured(
        val textCover: PrivacyCover,
        val shapes: Shapes,
        val density: Density,
        val messageLine: Float,
        val titleLine: Float,
    ) {
        /** The shape of the text's cover where it is [height] pixels high. */
        fun shapeAt(height: Float): Shape = textCover.shapeFor(Size(WIDTH, height), density)
    }

    private companion object {
        const val WIDTH = 200f
        const val TALL = 400f
    }
}
