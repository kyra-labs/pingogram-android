package dev.kyralabs.pingogram.feature.chat.ui.content

import androidx.activity.ComponentActivity
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** [mediaBox] where nothing limits its width: it is `mediaMaxWidth` wide rather than endless. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = SHAPE_WINDOW)
internal class MediaBoxTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `in a parent of unbounded width the box that fills its width is the widest media gets`() {
        composeRule.setContent {
            Row(Modifier.horizontalScroll(rememberScrollState())) { FillingBox() }
        }

        assertEquals(IntSize(MEDIA_MAX_WIDTH, MEDIA_MAX_WIDTH * 9 / 16), size())
    }

    @Test
    fun `asked for its intrinsic width the box that fills its width answers the widest media gets`() {
        composeRule.setContent {
            Box(Modifier.width(IntrinsicSize.Min)) { FillingBox() }
        }

        assertEquals(IntSize(MEDIA_MAX_WIDTH, MEDIA_MAX_WIDTH * 9 / 16), size())
    }

    @Test
    fun `in a bounded parent the box that fills its width takes all of it, wider than media otherwise get`() {
        composeRule.setContent {
            Box(Modifier.width(400.dp)) { FillingBox() }
        }

        assertEquals(IntSize(400.asPx(), 400.asPx() * 9 / 16), size())
    }

    @Composable
    private fun FillingBox() {
        Box(Modifier.testTag(TAG).mediaBox(WIDTH, HEIGHT, 360.dp, 120.dp, maxWidth = 320.dp, fillsWidth = true))
    }

    private fun size(): IntSize = composeRule.onNodeWithTag(TAG).fetchSemanticsNode().size

    private companion object {
        const val TAG = "box"
        const val WIDTH = 1280
        const val HEIGHT = 720
    }
}
