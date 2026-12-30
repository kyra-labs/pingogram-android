package dev.kyralabs.pingogram.core.data.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** The certificates of an app and of a file, on Android 8, which knows only the old field, and on newer ones. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 28, 35])
class ApkReaderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val packages = shadowOf(context.packageManager)
    private val reader = ApkReader(context)
    private val file = File("/data/update/pingogram.apk")

    private fun packageInfo(
        code: Int,
        vararg certificates: Signature,
    ) = PackageInfo().apply {
        packageName = context.packageName
        @Suppress("DEPRECATION") // The new field cannot be set on Android 8.
        versionCode = code
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            signingInfo = SigningInfo().also { shadowOf(it).setSignatures(certificates) }
        } else {
            @Suppress("DEPRECATION") // The only field Android 8 has.
            signatures = arrayOf(*certificates)
        }
    }

    @Test
    fun `reads who the running app and a file are`() {
        packages.installPackage(packageInfo(2_090_102, OURS))
        packages.setPackageArchiveInfo(file.path, packageInfo(2_100_002, OURS, THEIRS))

        assertEquals(
            ApkIdentity(context.packageName, 2_090_102, setOf(OURS.toCharsString())),
            reader.installed(),
        )
        assertEquals(
            ApkIdentity(context.packageName, 2_100_002, setOf(OURS.toCharsString(), THEIRS.toCharsString())),
            reader.archive(file),
        )
    }

    @Test
    fun `a file without a certificate, or that is no APK, is nobody's`() {
        packages.setPackageArchiveInfo(file.path, packageInfo(2_100_002))

        assertNull(reader.archive(file))
        assertNull(reader.archive(File("/data/update/missing.apk")))
    }

    private companion object {
        val OURS = Signature("0a0b")
        val THEIRS = Signature("0c0d")
    }
}
