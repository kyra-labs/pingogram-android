package dev.kyralabs.pingogram.core.ui.component

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * [LeaveEffect]: runs once, with its newest action, when the content around it leaves the screen; never without a
 * [Departure], and not once it has left the composition.
 */
@RunWith(RobolectricTestRunner::class)
class LeaveEffectTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val departure = Departure()
    private val runs = mutableListOf<Int>()

    @Test
    fun `runs once, with its newest action, as the content leaves`() {
        var version by mutableIntStateOf(1)
        composeRule.setContent {
            CompositionLocalProvider(LocalDeparture provides departure) {
                val current = version
                LeaveEffect { runs += current }
            }
        }
        composeRule.runOnIdle { version = 2 }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            departure.leave()
            departure.leave()
        }

        assertEquals(listOf(2), runs)
    }

    @Test
    fun `composed after the content left, it runs at once`() {
        var shown by mutableStateOf(false)
        composeRule.setContent {
            CompositionLocalProvider(LocalDeparture provides departure) {
                if (shown) LeaveEffect { runs += 1 }
            }
        }
        composeRule.runOnIdle { departure.leave() }

        composeRule.runOnIdle { shown = true }
        composeRule.waitForIdle()

        assertEquals(listOf(1), runs)
    }

    @Test
    fun `gone from the composition, or without a departure, it never runs`() {
        var shown by mutableStateOf(true)
        composeRule.setContent {
            CompositionLocalProvider(LocalDeparture provides departure) {
                if (shown) LeaveEffect { runs += 1 }
            }
            LeaveEffect { runs += 2 }
        }
        composeRule.runOnIdle { shown = false }
        composeRule.waitForIdle()

        composeRule.runOnIdle { departure.leave() }

        assertEquals(emptyList<Int>(), runs)
    }
}
