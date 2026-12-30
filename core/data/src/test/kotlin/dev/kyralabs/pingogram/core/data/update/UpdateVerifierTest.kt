package dev.kyralabs.pingogram.core.data.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

/** Every way a downloaded file can be the wrong one, each caught by itself. */
class UpdateVerifierTest {
    private val apk = ByteArray(100_000) { it.toByte() }
    private val file = File.createTempFile("update", ".apk").apply { deleteOnExit() }
    private val update = appUpdate(apk)
    private val installed = ApkIdentity("dev.kyralabs.pingogram", versionCode = 2_090_102, setOf("ours"))
    private val newer = installed.copy(versionCode = 2_100_002)

    private fun isGenuine(
        content: ByteArray = apk,
        archive: ApkIdentity? = newer,
        running: ApkIdentity? = installed,
    ): Boolean {
        file.writeBytes(content)
        return UpdateVerifier({ running }, { archive }).isGenuine(file, update)
    }

    @Test
    fun `the file of the release, signed as this app, is genuine`() {
        assertTrue(isGenuine())
    }

    @Test
    fun `another size or SHA-256 is not, however it is signed`() {
        assertFalse(isGenuine(content = apk.copyOf(apk.size - 1)))
        assertFalse(isGenuine(content = apk + 0))
        assertFalse(isGenuine(content = apk.copyOf().also { it[50_000] = (it[50_000] + 1).toByte() }))
        assertFalse(isGenuine(content = ByteArray(0)))
    }

    @Test
    fun `another certificate is not, nor one more or one less`() {
        assertFalse(isGenuine(archive = newer.copy(certificates = setOf("theirs"))))
        assertFalse(isGenuine(archive = newer.copy(certificates = setOf("ours", "theirs"))))
        assertFalse(isGenuine(archive = newer.copy(certificates = emptySet())))
        assertFalse(isGenuine(running = installed.copy(certificates = setOf("ours", "second"))))
    }

    @Test
    fun `another app, the same version and a lower one are not`() {
        assertFalse(isGenuine(archive = newer.copy(packageName = "dev.kyralabs.pingogram.debug")))
        assertFalse(isGenuine(archive = installed))
        assertFalse(isGenuine(archive = installed.copy(versionCode = 2_080_002)))
    }

    @Test
    fun `a file or an app that Android cannot read is not`() {
        assertFalse(isGenuine(archive = null))
        assertFalse(isGenuine(running = null))
        file.delete()
        val verifier = UpdateVerifier({ installed }, { throw IOException("read before its size") })
        assertFalse(verifier.isGenuine(file, update))
    }
}
