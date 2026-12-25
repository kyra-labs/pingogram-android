package dev.kyralabs.pingogram.feature.chats.ui.snow

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import dev.kyralabs.pingogram.core.testing.processLifecycleOf
import dev.kyralabs.pingogram.feature.chats.ui.ComponentActivityRegistration
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** What counts as an opening of the app (`REQUIREMENTS.md` FR-X31), by the process's real lifecycle and activities. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class HolidaySnowOpeningsTest {
    @get:Rule
    val componentActivity = ComponentActivityRegistration()

    private val process = processLifecycleOf(RuntimeEnvironment.getApplication())
    private val openings = HolidaySnowOpenings(process)

    @Test
    fun `a return is an opening, after a second and after a minute`() =
        inApp { activity ->
            for (away in listOf(1_000L, 60_000L)) {
                openings.spend()
                assertTrue("in the same opening", isSpent())

                activity.moveToState(Lifecycle.State.CREATED)
                idle(away)
                assertTrue("away for $away ms", isSpent())
                assertEquals(Lifecycle.State.CREATED, process.currentState)
                activity.moveToState(Lifecycle.State.RESUMED)

                assertFalse("back after $away ms", isSpent())
            }
        }

    @Test
    fun `a rotation is none`() =
        inApp { activity ->
            openings.spend()

            activity.recreate()
            idle(LONG_MILLIS)

            assertTrue(isSpent())
            assertEquals(Lifecycle.State.RESUMED, process.currentState)
        }

    @Test
    fun `the app's own second activity is none, nor is the way back from it`() {
        val first = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        openings.spend()

        first.pause()
        val second = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        first.stop()
        idle(LONG_MILLIS)
        assertTrue("in the second", isSpent())

        second.pause()
        first.restart().start().resume()
        second.stop().destroy()
        idle(LONG_MILLIS)
        assertTrue("back in the first", isSpent())
        assertEquals(Lifecycle.State.RESUMED, process.currentState)
        first.pause().stop().destroy()
    }

    private fun inApp(test: (ActivityScenario<ComponentActivity>) -> Unit) =
        ActivityScenario.launch(ComponentActivity::class.java).use(test)

    private fun isSpent(): Boolean = runBlocking { openings.isSpent.first() }

    private fun idle(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    private companion object {
        /** Longer than the process's lifecycle waits before it says that the app is out of sight. */
        const val LONG_MILLIS = 2_000L
    }
}
