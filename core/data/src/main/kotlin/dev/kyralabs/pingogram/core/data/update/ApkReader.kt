package dev.kyralabs.pingogram.core.data.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import java.io.File

/** Reads who the running app and an APK are, from Android's `PackageManager`. */
internal class ApkReader(
    private val context: Context,
) {
    private val packages: PackageManager get() = context.packageManager

    /** The app that is running. */
    fun installed(): ApkIdentity? = packages.getPackageInfo(context.packageName, SIGNERS).toIdentity()

    /** The APK in [file]; null when it is none, or its signature is broken or missing. */
    fun archive(file: File): ApkIdentity? = packages.getPackageArchiveInfo(file.path, SIGNERS)?.toIdentity()

    private fun PackageInfo.toIdentity(): ApkIdentity? {
        val certificates = signers().mapTo(mutableSetOf(), Signature::toCharsString)
        if (certificates.isEmpty()) return null
        return ApkIdentity(packageName, PackageInfoCompat.getLongVersionCode(this), certificates)
    }

    /** Every certificate the current signature is made with; not the ones a rotated key had before. */
    @Suppress("DEPRECATION") // The only field Android 8 has.
    private fun PackageInfo.signers(): List<Signature> {
        val hasSigningInfo = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
        return (if (hasSigningInfo) signingInfo?.apkContentsSigners else signatures).orEmpty().filterNotNull()
    }

    private companion object {
        /**
         * Android 8 knows only the old flag. Android 9 reads a file's signature only with the old flag, and fills in
         * the new field only with the new one.
         */
        @Suppress("DEPRECATION") // See above.
        val SIGNERS: Int =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNATURES or PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
    }
}
