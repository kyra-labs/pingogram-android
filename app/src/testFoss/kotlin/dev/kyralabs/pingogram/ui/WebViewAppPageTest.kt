package dev.kyralabs.pingogram.ui

import android.app.Application
import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** "Update" for an outdated WebView in `foss`, which leaves Google Play out: WebView's app details. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class WebViewAppPageTest {
    @Test
    fun `opens WebView's app details in the system's settings`() {
        val application = RuntimeEnvironment.getApplication()

        application.openWebViewAppPage()

        val opened = shadowOf(application).nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened.action)
        assertEquals("package:com.google.android.webview", opened.dataString)
    }
}
