package dev.kyralabs.pingogram.core.data.update

import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import dev.kyralabs.pingogram.core.domain.model.AppUpdateFile
import kotlinx.collections.immutable.persistentListOf
import java.security.MessageDigest

/** An update whose file is [apk]. */
internal fun appUpdate(
    apk: ByteArray,
    versionName: String = "2.10.0",
    versionCode: Long = 2_100_000,
): AppUpdate {
    val sha256 = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
    val file = AppUpdateFile("pingogram-$versionName-arm64-v8a.apk", apk.size.toLong(), sha256)
    return AppUpdate(versionName, versionCode, date = null, notes = persistentListOf(), file = file)
}
