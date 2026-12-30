package dev.kyralabs.pingogram.core.data.update

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Which releases an installed build is offered, and which of a release's files. */
@RunWith(RobolectricTestRunner::class)
class InstalledBuildTest {
    private val build =
        InstalledBuild(versionCode = 2_090_100, flavor = "foss", sdk = 36, abis = listOf("arm64-v8a", "armeabi-v7a"))

    private fun manifest(text: String = updateJson()) = checkNotNull(UpdateManifestParser.parse(text))

    @Test
    fun `is newer only with a higher version code, on a phone it runs on`() {
        assertTrue(manifest().isNewerFor(build))
        assertFalse(manifest().isNewerFor(build.copy(versionCode = 2_100_000)))
        assertFalse(manifest().isNewerFor(build.copy(versionCode = 2_110_000)))
        assertTrue(manifest().isNewerFor(build.copy(sdk = 26)))
        assertFalse(manifest(updateJson { put("minSdk", 37) }).isNewerFor(build))
    }

    @Test
    fun `offers the installed flavor's file for the phone's first ABI`() {
        val phones =
            mapOf(
                listOf("arm64-v8a", "armeabi-v7a") to "arm64-v8a",
                listOf("armeabi-v7a", "armeabi") to "armeabi-v7a",
                listOf("x86_64", "x86", "arm64-v8a") to "x86_64",
                // No file of its own first, then one that has.
                listOf("riscv64", "arm64-v8a") to "arm64-v8a",
                listOf("x86") to "universal",
                emptyList<String>() to "universal",
            )

        phones.forEach { (abis, abi) ->
            val foss = manifest().updateFor(build.copy(abis = abis))
            val gms = manifest().updateFor(build.copy(abis = abis, flavor = "gms"))

            assertEquals("pingogram-2.10.0-$abi.apk", foss?.file?.name)
            assertEquals("pingogram-2.10.0-$abi-gms.apk", gms?.file?.name)
        }
    }

    @Test
    fun `offers nothing without a file of the flavor`() {
        assertNull(manifest().updateFor(build.copy(flavor = "")))
        assertNull(manifest(updateJson { put("files", JSONArray()) }).updateFor(build))
    }
}
