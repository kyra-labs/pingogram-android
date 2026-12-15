package dev.kyralabs.pingogram.ui

import android.app.Application
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** "Update" for an outdated WebView in `gms`: its page in the Play Store app. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class WebViewAppPageTest {
    @Test
    fun `opens WebView's page in the Play Store app`() {
        val application = RuntimeEnvironment.getApplication()

        application.openWebViewAppPage()

        val opened = shadowOf(application).nextStartedActivity
        assertEquals(
            listOf(Intent.ACTION_VIEW, "market://details?id=com.google.android.webview", "com.android.vending"),
            listOf(opened.action, opened.dataString, opened.`package`),
        )
    }
}
