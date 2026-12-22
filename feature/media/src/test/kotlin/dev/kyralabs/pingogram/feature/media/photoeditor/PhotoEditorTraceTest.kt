package dev.kyralabs.pingogram.feature.media.photoeditor

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.ui.trace.PhotoEditorTrace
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

/** `openPhotoEditor`, which `PhotoEditorBenchmark` measures, runs from "Edit" until the editor has drawn the photo. */
@RunWith(RobolectricTestRunner::class)
class PhotoEditorTraceTest {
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
        PhotoEditorTrace.end()
        ShadowTrace.reset()
    }

    @Test
    fun `the section ends in the frame after the one that shows the photo`() {
        var shown by mutableStateOf(false)
        var composed = false
        composeRule.setContent {
            if (shown) SideEffect { composed = true }
            PhotoEditorTraceEffect(shown)
        }
        PhotoEditorTrace.begin()
        composeRule.waitForIdle()
        assertEquals(listOf(PhotoEditorTrace.SECTION), openSections())

        composeRule.mainClock.autoAdvance = false
        Snapshot.withMutableSnapshot { shown = true }
        composeRule.mainClock.advanceTimeUntil { composed }
        assertEquals(listOf(PhotoEditorTrace.SECTION), openSections())

        composeRule.mainClock.advanceTimeByFrame()
        assertEquals(emptyList<String>(), openSections())
    }

    @Test
    fun `an opening given up for another ends, and an end without an opening writes nothing`() {
        PhotoEditorTrace.end()
        assertEquals(0, ShadowTrace.getPreviousAsyncSections().size)

        PhotoEditorTrace.begin()
        PhotoEditorTrace.begin()

        assertEquals(listOf(PhotoEditorTrace.SECTION), openSections())
        assertEquals(1, ShadowTrace.getPreviousAsyncSections().size)
    }

    private fun openSections(): List<String> = ShadowTrace.getCurrentAsyncSections().map { it.sectionName }
}
