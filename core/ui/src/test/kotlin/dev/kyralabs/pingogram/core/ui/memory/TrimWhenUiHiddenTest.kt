package dev.kyralabs.pingogram.core.ui.memory

import android.content.ComponentCallbacks2
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** [trimWhenUiHidden]: a cache's trim runs once the app's screens are hidden, and at every level above. */
@RunWith(RobolectricTestRunner::class)
class TrimWhenUiHiddenTest {
    private val application = RuntimeEnvironment.getApplication()

    @Test
    fun `trims from the UI hidden level on, and not below it`() {
        var trims = 0
        application.trimWhenUiHidden { trims++ }

        application.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN - 1)
        val belowHidden = trims
        application.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        application.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)

        assertEquals(0, belowHidden)
        assertEquals(2, trims)
    }
}
