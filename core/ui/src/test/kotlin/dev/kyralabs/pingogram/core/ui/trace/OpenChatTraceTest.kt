package dev.kyralabs.pingogram.core.ui.trace

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowTrace

/**
 * The open-chat trace's steps, marks and measures on Robolectric, whose [ShadowTrace] keeps the sections: each is
 * balanced, one step of a name runs at a time, and a traced measure changes no size.
 */
@RunWith(RobolectricTestRunner::class)
class OpenChatTraceTest {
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

    @Before
    fun resetTrace() {
        ShadowTrace.reset()
    }

    @Test
    fun `a step runs from its begin to its end, and an end without a begin writes nothing`() {
        OpenChatTrace.endStep(STEP)
        OpenChatTrace.beginStep(STEP)

        assertEquals(listOf(STEP), openSteps())

        OpenChatTrace.endStep(STEP)
        OpenChatTrace.endStep(STEP)

        assertEquals(emptyList<String>(), openSteps())
        assertEquals(1, endedSteps(STEP))
    }

    @Test
    fun `a step begun again ends the one still open, so one of a name runs at a time`() {
        OpenChatTrace.beginStep(AGAIN)
        OpenChatTrace.beginStep(AGAIN)

        assertEquals(listOf(AGAIN), openSteps())
        assertEquals(1, endedSteps(AGAIN))

        // ShadowTrace keeps the ended sections as a set of name and cookie, so the second one ended counts once.
        OpenChatTrace.endStep(AGAIN)

        assertEquals(emptyList<String>(), openSteps())
    }

    @Test
    fun `a mark is a section ended at once`() {
        OpenChatTrace.mark(MARK)

        assertEquals(emptyList<String>(), ShadowTrace.getCurrentSections().toList())
        assertEquals(1, ShadowTrace.getPreviousSections().count { it == MARK })
    }

    @Test
    fun `a mark is written where its condition turns true, not while it stays true, and again after false`() {
        var condition by mutableStateOf(false)
        var other by mutableIntStateOf(0)
        composeRule.setContent {
            MarkWhen(MARK, condition)
            // Recomposes the caller while the condition stays as it is.
            other.toString()
        }
        composeRule.waitForIdle()
        assertEquals(0, marks())

        condition = true
        composeRule.waitForIdle()
        other++
        composeRule.waitForIdle()
        assertEquals(1, marks())

        condition = false
        composeRule.waitForIdle()
        condition = true
        composeRule.waitForIdle()
        assertEquals(2, marks())
    }

    @Test
    fun `a traced measure keeps the size it measures and writes a section for each measure`() {
        var side by mutableStateOf(40.dp)
        var traced = IntSize.Zero
        var plain = IntSize.Zero
        composeRule.setContent {
            Box(Modifier.tracedMeasure(MEASURE).size(side).onSizeChanged { traced = it })
            Box(Modifier.size(side).onSizeChanged { plain = it })
        }
        composeRule.waitForIdle()
        val first = measures()
        side = 60.dp
        composeRule.waitForIdle()

        assertEquals(plain, traced)
        assertEquals(with(composeRule.density) { 60.dp.roundToPx() }, traced.width)
        assertEquals(emptyList<String>(), ShadowTrace.getCurrentSections().toList())
        assertTrue("first: $first, then: ${measures()}", first >= 1 && measures() > first)
    }

    private fun openSteps(): List<String> = ShadowTrace.getCurrentAsyncSections().map { it.sectionName }

    private fun endedSteps(name: String): Int = ShadowTrace.getPreviousAsyncSections().count { it.sectionName == name }

    private fun measures(): Int = ShadowTrace.getPreviousSections().count { it == MEASURE }

    private fun marks(): Int = ShadowTrace.getPreviousSections().count { it == MARK }

    private companion object {
        // Names of their own: the steps open are kept for the process, across tests.
        const val STEP = "test.openChat.step"
        const val AGAIN = "test.openChat.again"
        const val MARK = "test.openChat.mark"
        const val MEASURE = "test.openChat.measure"
    }
}
