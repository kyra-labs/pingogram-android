package dev.kyralabs.pingogram

import android.app.Application
import dev.kyralabs.pingogram.update.AppUpdateReceiver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * What a build that updates itself declares on top (`src/selfUpdate`, owner approval 2026-12-29), and that the build
 * tested here, which does not, has none of it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SelfUpdateManifestTest {
    @Test
    fun `asks for one permission, and keeps its receiver to itself`() {
        val manifest = parseManifest(File("src/selfUpdate/AndroidManifest.xml"))

        assertEquals(
            listOf("android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION"),
            manifest.elements("uses-permission").map { it.androidAttribute("name") },
        )
        val receiver = manifest.elements("receiver").single()
        assertEquals(AppUpdateReceiver::class.java.name, receiver.androidAttribute("name"))
        assertEquals("false", receiver.androidAttribute("exported"))
        assertEquals(
            listOf("android.intent.action.MY_PACKAGE_REPLACED"),
            receiver.elements("action").map { it.androidAttribute("name") },
        )
    }

    @Test
    fun `a build that doesn't update itself declares nothing of it`() {
        val manifest = mergedManifest()
        val declared = manifest.elements("uses-permission") + manifest.elements("receiver")
        val names = declared.map { it.androidAttribute("name") }

        assertTrue(names.none { "UPDATE_PACKAGES" in it || it == AppUpdateReceiver::class.java.name })
    }
}
