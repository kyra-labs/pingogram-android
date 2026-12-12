package dev.kyralabs.pingogram.core.notifications

import android.app.Application
import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** The transfers notification's way to the Downloads page, read back only from its own intent. */
@RunWith(RobolectricTestRunner::class)
class DownloadsIntentsTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    init {
        context.registerLauncherActivity()
    }

    private fun opened(): Intent = shadowOf(DownloadsIntents.openDownloadsPendingIntent(context)).savedIntent

    @Test
    fun `its own intent opens the page, in the app's launcher activity`() {
        val intent = opened()

        assertTrue(DownloadsIntents.opensDownloads(intent))
        assertTrue(intent.component?.packageName == context.packageName)
    }

    @Test
    fun `not when replayed from the recent apps`() {
        val replayed = opened().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)

        assertFalse(DownloadsIntents.opensDownloads(replayed))
    }

    @Test
    fun `not for another page, a link, or nothing`() {
        val catchUp = shadowOf(CatchUpIntents.openCatchUpPendingIntent(context)).savedIntent
        val link = Intent(Intent.ACTION_VIEW, Uri.parse("https://downloads.example.org"))

        assertFalse(DownloadsIntents.opensDownloads(catchUp))
        assertFalse(DownloadsIntents.opensDownloads(link))
        assertFalse(DownloadsIntents.opensDownloads(null))
        assertFalse(CatchUpIntents.opensCatchUp(opened()))
    }
}
