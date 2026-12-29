package dev.kyralabs.pingogram.core.notifications

import android.app.Application
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** An update's notification's way to the Update page, read back only from its own intent. */
@RunWith(RobolectricTestRunner::class)
class AppUpdateIntentsTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    init {
        context.registerLauncherActivity()
    }

    private fun opened(): Intent = shadowOf(AppUpdateIntents.openUpdatePendingIntent(context)).savedIntent

    @Test
    fun `its own intent opens the page, in the app's launcher activity`() {
        val intent = opened()

        assertTrue(AppUpdateIntents.opensUpdate(intent))
        assertEquals(context.packageName, intent.component?.packageName)
    }

    @Test
    fun `not when replayed from the recent apps, for another page, or for nothing`() {
        val replayed = opened().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        val downloads = shadowOf(DownloadsIntents.openDownloadsPendingIntent(context)).savedIntent

        assertFalse(AppUpdateIntents.opensUpdate(replayed))
        assertFalse(AppUpdateIntents.opensUpdate(downloads))
        assertFalse(AppUpdateIntents.opensUpdate(null))
        assertFalse(DownloadsIntents.opensDownloads(opened()))
    }
}
