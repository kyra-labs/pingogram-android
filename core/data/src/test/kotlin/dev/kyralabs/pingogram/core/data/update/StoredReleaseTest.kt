package dev.kyralabs.pingogram.core.data.update

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The release that is kept on the device says the same as the one GitHub sent, in as little as it can. */
@RunWith(RobolectricTestRunner::class)
class StoredReleaseTest {
    private val build = InstalledBuild(versionCode = 2_090_100, "gms", sdk = 36, abis = listOf("x86_64", "arm64-v8a"))

    @Test
    fun `reads back as the same update`() {
        listOf(updateJson(), updateJson { listOf("date", "notes").forEach(::remove) }).forEach { text ->
            val release = checkNotNull(UpdateManifestParser.parse(text))

            val stored = checkNotNull(UpdateManifestParser.parse(release.toStoredJson(build)))

            assertEquals(release.updateFor(build), stored.updateFor(build))
            assertEquals(release.copy(files = stored.files), stored)
        }
    }

    @Test
    fun `keeps only this build's file and nothing unknown`() {
        val release = checkNotNull(UpdateManifestParser.parse(updateJson { put("extra", "x".repeat(100_000)) }))

        val stored = release.toStoredJson(build)

        assertEquals(1, JSONObject(stored).getJSONArray("files").length())
        assertTrue(stored.length < 1_000)
    }
}
