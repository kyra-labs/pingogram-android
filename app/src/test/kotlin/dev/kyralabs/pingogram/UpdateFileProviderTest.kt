package dev.kyralabs.pingogram

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import dev.kyralabs.pingogram.core.ui.file.ExternalFileResult
import dev.kyralabs.pingogram.core.ui.file.viewUpdateFile
import dev.kyralabs.pingogram.ui.ProviderPathsForgotten
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** The app's `FileProvider` with `core:ui`'s `UpdateFiles`: the downloaded update, and no other file of its folder. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class UpdateFileProviderTest {
    private val context = RuntimeEnvironment.getApplication()

    @get:Rule
    val providerPaths = ProviderPathsForgotten()

    private fun file(path: String): File =
        File(context.noBackupFilesDir, path).apply { parentFile!!.mkdirs() }.apply { writeText("content") }

    @Test
    fun `the update opens in Android's installer, with a read grant`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val apk = file("update/pingogram-2.10.0-arm64-v8a.apk")

        assertEquals(ExternalFileResult.Started, activity.viewUpdateFile(apk.path))

        val view = shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, view.action)
        assertEquals("application/vnd.android.package-archive", view.type)
        val name = "pingogram-2.10.0-arm64-v8a.apk"
        assertEquals(Uri.parse("content://${context.packageName}.files/update/$name"), view.data)
        assertTrue(view.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }

    @Test
    fun `no other file is handed out`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val outside = file("androidx.work.workdb")
        val below = file("update/more/other.apk")
        file("update/pingogram.apk")

        listOf(
            outside.path,
            below.path,
            "${context.noBackupFilesDir}/update/../androidx.work.workdb",
            "${context.noBackupFilesDir}/update/gone.apk",
        ).forEach { assertEquals(it, ExternalFileResult.Unavailable, activity.viewUpdateFile(it)) }
        assertNull(shadowOf(activity).nextStartedActivity)
    }
}
