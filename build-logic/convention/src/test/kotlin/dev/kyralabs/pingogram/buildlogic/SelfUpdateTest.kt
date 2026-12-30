package dev.kyralabs.pingogram.buildlogic

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SelfUpdateTest {
    private val buildTypes = listOf("release", "debug", "benchmarkRelease", "nonMinifiedRelease")

    @Test
    fun `of the APKs, only a release's updates itself`() {
        assertEquals(listOf("release"), enabled(selfUpdate()))
    }

    @Test
    fun `an unsigned release, which a store signs, never updates itself`() {
        assertEquals(emptyList<String>(), enabled(selfUpdate(unsignedRelease = true)))
    }

    @Test
    fun `a bundle never updates itself, whatever else the build asks for`() {
        assertEquals(emptyList<String>(), enabled(selfUpdate(bundle = true)))
        assertEquals(emptyList<String>(), enabled(selfUpdate(bundle = true, unsignedRelease = true)))
        assertEquals(emptyList<String>(), enabled(selfUpdate(bundle = true, feed = FEED)))
    }

    @Test
    fun `an address to read turns the updater on in benchmarkRelease and is refused everywhere else`() {
        val selfUpdate = selfUpdate(feed = FEED)

        assertTrue(selfUpdate.isEnabled("benchmarkRelease"))
        assertEquals(FEED, selfUpdate.feed)
        assertNull(selfUpdate.refusal("fossBenchmarkRelease", "benchmarkRelease"))
        for (buildType in buildTypes - "benchmarkRelease") {
            val refusal = selfUpdate.refusal("foss", buildType)
            assertTrue(refusal != null && "pingogram.updateFeed" in refusal && "benchmarkRelease" in refusal, refusal)
        }
        assertNotNull(selfUpdate.bundleRefusal("fossBenchmarkRelease", "benchmarkRelease"))
    }

    @Test
    fun `without an address nothing is refused`() {
        for (selfUpdate in listOf(selfUpdate(), selfUpdate(feed = ""))) {
            assertNull(selfUpdate.feed)
            for (buildType in buildTypes) assertNull(selfUpdate.refusal("foss", buildType))
        }
    }

    @Test
    fun `the address is https or this computer's, through adb reverse`() {
        for (feed in listOf(FEED, "http://localhost/update.json", "https://example.org/update.json")) {
            assertEquals(feed, selfUpdate(feed = feed).feed)
        }
        val unreachable =
            listOf(
                "http://example.org/update.json",
                "http://127.0.0.1:8000/update.json",
                "http://localhost.example.org/",
                "file:///sdcard/update.json",
                "localhost:8000",
                "https://example.org/\"+x+\"",
            )
        for (feed in unreachable) {
            val error = assertThrows(IllegalArgumentException::class.java, { selfUpdate(feed = feed) }, feed)
            assertTrue(feed in error.message.orEmpty(), error.message)
        }
    }

    @Test
    fun `a bundle asked for without its task's full name is refused, as it would hold the updater`() {
        val refusal = selfUpdate().bundleRefusal("gmsRelease", "release")

        assertTrue(refusal != null && "bundleGmsRelease" in refusal && "Google Play" in refusal, refusal)
        assertNull(selfUpdate(bundle = true).bundleRefusal("gmsRelease", "release"))
        assertNull(selfUpdate().bundleRefusal("gmsDebug", "debug"))
    }

    @Test
    fun `a bundle's manifest must not request to update packages`() {
        val message = SelfUpdate.manifestRefusal("gmsRelease", manifest(permission("uses-permission")))

        assertTrue(message != null && "gmsRelease" in message && SelfUpdate.PERMISSION in message, message)
        assertNotNull(SelfUpdate.manifestRefusal("gmsRelease", manifest(permission("uses-permission-sdk-23"))))
    }

    @Test
    fun `a build names the support address exactly where it updates itself`() {
        val builds =
            listOf(
                selfUpdate(),
                selfUpdate(unsignedRelease = true),
                selfUpdate(bundle = true),
                selfUpdate(bundle = true, unsignedRelease = true),
                selfUpdate(feed = FEED),
                selfUpdate(bundle = true, feed = FEED),
            )
        for (build in builds) {
            for (buildType in buildTypes) {
                val expected = "https://buymeacoffee.com/kyralabs".takeIf { build.isEnabled(buildType) }

                assertEquals(expected, build.supportUrl(buildType), buildType)
            }
        }
    }

    @Test
    fun `no bundle and no unsigned release, which a store signs, names the support address`() {
        for (buildType in buildTypes) {
            assertNull(selfUpdate(bundle = true).supportUrl(buildType), buildType)
            assertNull(selfUpdate(bundle = true, feed = FEED).supportUrl(buildType), buildType)
        }
        assertNull(selfUpdate(unsignedRelease = true).supportUrl("release"))
        assertEquals("https://buymeacoffee.com/kyralabs", selfUpdate().supportUrl("release"))
    }

    @Test
    fun `other permissions and a comment that names it are fine`() {
        val others =
            permission("uses-permission", "android.permission.REQUEST_INSTALL_PACKAGES") +
                "<!-- No ${SelfUpdate.PERMISSION} here. -->"

        assertNull(SelfUpdate.manifestRefusal("gmsRelease", manifest(others)))
    }

    private fun selfUpdate(
        bundle: Boolean = false,
        unsignedRelease: Boolean = false,
        feed: String? = null,
    ) = SelfUpdate(bundle, unsignedRelease, feed)

    private fun enabled(selfUpdate: SelfUpdate) = buildTypes.filter(selfUpdate::isEnabled)

    private fun permission(
        element: String,
        name: String = SelfUpdate.PERMISSION,
    ) = "<$element android:name=\"$name\" />"

    private fun manifest(content: String) =
        "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">$content<application /></manifest>"

    private companion object {
        const val FEED = "http://localhost:8000/update.json"
    }
}
