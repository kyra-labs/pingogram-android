package dev.kyralabs.pingogram.core.notifications

import android.content.ComponentCallbacks2
import dev.kyralabs.pingogram.core.domain.model.AppearanceSettings
import dev.kyralabs.pingogram.core.domain.model.ColorSource
import dev.kyralabs.pingogram.core.testing.FakeAppearanceRepository
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** [AvatarIcons] keeps the avatars it drew for notifications and shortcuts, until the app's screens are hidden. */
@RunWith(RobolectricTestRunner::class)
class AvatarIconsTest {
    @Test
    fun `an avatar is drawn once, and again after the app's screens were hidden`() =
        runTest {
            val harness = NotificationsHarness(this)
            val avatars =
                AvatarIcons(
                    harness.context,
                    harness.files,
                    FakeAppearanceRepository(AppearanceSettings(colorSource = ColorSource.Basic)),
                    StandardTestDispatcher(testScheduler),
                )

            val first = avatars.bitmap(photo = null, id = USER_ID, name = "Ada", sizePx = SIZE_PX)
            val again = avatars.bitmap(photo = null, id = USER_ID, name = "Ada", sizePx = SIZE_PX)
            harness.context.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
            val afterHidden = avatars.bitmap(photo = null, id = USER_ID, name = "Ada", sizePx = SIZE_PX)

            assertSame(first, again)
            assertNotSame(first, afterHidden)
        }

    private companion object {
        const val USER_ID = 7L
        const val SIZE_PX = 64
    }
}
