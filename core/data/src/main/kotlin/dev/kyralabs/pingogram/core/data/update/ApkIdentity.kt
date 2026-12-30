package dev.kyralabs.pingogram.core.data.update

/**
 * What an app is to Android: its package, its version code (with the ABI's digit) and the certificates it is signed
 * with, as SHA-256 or in full; only equality counts.
 */
internal data class ApkIdentity(
    val packageName: String,
    val versionCode: Long,
    val certificates: Set<String>,
)
