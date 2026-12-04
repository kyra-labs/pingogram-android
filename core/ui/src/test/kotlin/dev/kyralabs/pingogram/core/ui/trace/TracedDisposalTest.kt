package dev.kyralabs.pingogram.core.ui.trace

import android.content.ComponentName
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.viewinterop.AndroidView
import org.junit.Assert.assertEquals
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
 * [tracedDisposal] on Robolectric, whose [ShadowTrace] keeps the open sections: what leaves the composition with its
 * content runs inside its section, effects, list items and Android views alike; nothing else does; the section ends.
 */
@RunWith(RobolectricTestRunner::class)
class TracedDisposalTest {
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

    /** The sections open as each recorded disposal ran, by who ran it. */
    private val seen = mutableMapOf<String, List<String>>()

    @Before
    fun resetTrace() {
        ShadowTrace.reset()
    }

    @Test
    fun `what leaves with its content runs in its section, list items and android views too, and it ends`() {
        var shown by mutableStateOf(true)
        composeRule.setContent {
            if (shown) {
                Recorded("outside")
                tracedDisposal(SECTION) {
                    Recorded("effect")
                    LazyColumn { item { Recorded("item") } }
                    AndroidView(
                        factory = ::View,
                        onRelease = { seen["view"] = openDisposals() },
                    )
                }
            }
        }
        composeRule.waitForIdle()

        shown = false
        composeRule.waitForIdle()

        assertEquals(listOf(SECTION), seen["effect"]?.filter { it == SECTION })
        assertEquals(listOf(SECTION), seen["item"]?.filter { it == SECTION })
        assertEquals(listOf(SECTION), seen["view"]?.filter { it == SECTION })
        assertEquals(emptyList<String>(), seen["outside"]?.filter { it == SECTION })
        assertEquals(emptyList<String>(), openDisposals())
        assertEquals(1, ShadowTrace.getPreviousAsyncSections().count { it.sectionName == SECTION })
    }

    @Test
    fun `while its content stays, recomposing traces nothing`() {
        var count by mutableIntStateOf(0)
        composeRule.setContent {
            tracedDisposal(SECTION) { Recorded("effect$count") }
        }
        composeRule.waitForIdle()

        count = 1
        composeRule.waitForIdle()

        assertEquals(emptyList<String>(), seen["effect0"]?.filter { it == SECTION })
        assertEquals(0, ShadowTrace.getPreviousAsyncSections().count { it.sectionName == SECTION })
        assertEquals(emptyList<String>(), openDisposals())
    }

    @Test
    fun `returns what its content returns`() {
        var value = 0
        composeRule.setContent { value = tracedDisposal(SECTION) { 42 } }
        composeRule.waitForIdle()

        assertEquals(42, value)
    }

    @Test
    fun `a section traces its block, ended even when the block throws`() {
        val inside = TeardownTrace.section(SECTION) { ShadowTrace.getCurrentSections().toList() }
        runCatching { TeardownTrace.section(SECTION) { error("thrown") } }

        assertEquals(listOf(SECTION), inside.filter { it == SECTION })
        assertEquals(emptyList<String>(), ShadowTrace.getCurrentSections().toList())
        assertEquals(2, ShadowTrace.getPreviousSections().count { it == SECTION })
    }

    /** Records, as [name], the disposal sections open as it leaves the composition. */
    @Composable
    private fun Recorded(name: String) {
        DisposableEffect(name) { onDispose { seen[name] = openDisposals() } }
    }

    /** The async sections open now, by name: those of [tracedDisposal]. */
    private fun openDisposals(): List<String> = ShadowTrace.getCurrentAsyncSections().map { it.sectionName }

    private companion object {
        const val SECTION = "test.dispose"
    }
}
