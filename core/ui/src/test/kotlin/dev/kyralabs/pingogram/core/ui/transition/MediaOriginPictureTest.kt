package dev.kyralabs.pingogram.core.ui.transition

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Which picture a [mediaOrigin] finds among what is marked with [mediaOriginPicture] inside it, and when it asks. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class MediaOriginPictureTest {
    // Declares the activity to Robolectric, as ui-test-manifest would.
    @get:Rule(order = 0)
    val activityRegistration =
        object : ExternalResource() {
            override fun before() {
                val application = RuntimeEnvironment.getApplication()
                shadowOf(application.packageManager)
                    .addActivityIfNotPresent(ComponentName(application, ComponentActivity::class.java))
            }
        }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val flight = MediaFlight()
    private val shape = RoundedCornerShape(8.dp)
    private val real = ImageBitmap(REAL_WIDTH, REAL_HEIGHT)
    private val other = ImageBitmap(OTHER_WIDTH, OTHER_HEIGHT)
    private val blurred = ImageBitmap(BLURRED_SIZE, BLURRED_SIZE)
    private var realResult: ImageBitmap? = real
    private var placeholderResult: ImageBitmap? = blurred
    private var asked = 0
    private var left by mutableStateOf(0)

    private fun show(content: @Composable () -> Unit) {
        composeRule.setContent {
            CompositionLocalProvider(LocalMediaFlight provides flight) {
                Box(Modifier.size(PARENT_SIZE.dp)) { content() }
            }
        }
        composeRule.waitForIdle()
    }

    @Composable
    private fun Origin(content: @Composable () -> Unit) {
        Box(
            Modifier
                .offset { IntOffset(left, 0) }
                .size(BOX_SIZE.dp)
                .mediaOrigin(ID, shape),
        ) { content() }
    }

    @Composable
    private fun Real() = Box(Modifier.size(BOX_SIZE.dp).mediaOriginPicture { realResult })

    @Composable
    private fun Placeholder() =
        Box(Modifier.size(BOX_SIZE.dp).mediaOriginPicture(placeholder = true) { placeholderResult })

    @Test
    fun `a picture marked on a child box is the origin's picture and sizes its crop`() {
        show { Origin { Real() } }

        val end = checkNotNull(flight.origin(KEY))

        assertSame(real, flight.originPicture(KEY))
        assertEquals(cropFill(end.visible, REAL_WIDTH, REAL_HEIGHT), end.picture)
    }

    @Test
    fun `a picture marked on the same modifier chain after the origin is found`() {
        show {
            Box(
                Modifier
                    .size(BOX_SIZE.dp)
                    .mediaOrigin(ID, shape)
                    .mediaOriginPicture { real },
            )
        }

        assertSame(real, flight.originPicture(KEY))
    }

    @Test
    fun `a picture marked on a grandchild is found`() {
        show { Origin { Box { Box { Real() } } } }

        assertSame(real, flight.originPicture(KEY))
    }

    @Test
    fun `the real picture wins over a placeholder drawn before it`() {
        show {
            Origin {
                Placeholder()
                Real()
            }
        }

        assertSame(real, flight.originPicture(KEY))
    }

    @Test
    fun `the real picture wins over a placeholder drawn after it`() {
        show {
            Origin {
                Real()
                Placeholder()
            }
        }

        assertSame(real, flight.originPicture(KEY))
    }

    @Test
    fun `the placeholder is the picture while the real one has none and null when neither has`() {
        show {
            Origin {
                Real()
                Placeholder()
            }
        }
        realResult = null
        assertSame(blurred, flight.originPicture(KEY))

        placeholderResult = null
        assertNull(flight.originPicture(KEY))
    }

    @Test
    fun `the first of two placeholders in layout order is the picture`() {
        show {
            Origin {
                Box(Modifier.size(BOX_SIZE.dp).mediaOriginPicture(placeholder = true) { blurred })
                Box(Modifier.size(BOX_SIZE.dp).mediaOriginPicture(placeholder = true) { other })
            }
        }

        assertSame(blurred, flight.originPicture(KEY))
    }

    @Test
    fun `a picture marked outside the origin is not its picture`() {
        show {
            Origin { }
            Real()
        }

        assertNull(flight.originPicture(KEY))
    }

    @Test
    fun `the picture lambdas are not asked until a flight asks`() {
        show {
            Origin {
                Box(Modifier.size(BOX_SIZE.dp).mediaOriginPicture { asked++.let { real } })
                Box(Modifier.size(BOX_SIZE.dp).mediaOriginPicture(placeholder = true) { asked++.let { blurred } })
            }
        }

        composeRule.runOnIdle { left += SHIFT }
        composeRule.waitForIdle()
        repeat(FRAMES) { composeRule.mainClock.advanceTimeByFrame() }
        assertEquals(0, asked)

        flight.originPicture(KEY)

        assertTrue("asked $asked times", asked >= 1)
    }

    @Test
    fun `a changed result is seen on the next ask without recomposing`() {
        var compositions = 0
        show {
            compositions++
            Origin { Real() }
        }
        assertSame(real, flight.originPicture(KEY))
        val count = compositions

        realResult = other

        assertSame(other, flight.originPicture(KEY))
        assertEquals(count, compositions)
    }

    private companion object {
        const val ID = 7L
        val KEY = MediaFlightKey(0L, ID)
        const val PARENT_SIZE = 300
        const val BOX_SIZE = 100
        const val SHIFT = 60
        const val FRAMES = 5
        const val REAL_WIDTH = 16
        const val REAL_HEIGHT = 8
        const val OTHER_WIDTH = 8
        const val OTHER_HEIGHT = 16
        const val BLURRED_SIZE = 4
    }
}
