package dev.kyralabs.pingogram.core.data.update

import dev.kyralabs.pingogram.core.domain.model.AppUpdateFile
import dev.kyralabs.pingogram.core.domain.model.AppUpdateNotes
import kotlinx.collections.immutable.ImmutableList
import java.time.LocalDate

/** A release's `update.json` (`docs/adr/0056-in-app-updater.md`), as [UpdateManifestParser] accepted it. */
internal data class UpdateManifest(
    val versionName: String,
    val versionCode: Long,
    val minSdk: Long,
    val date: LocalDate?,
    val notes: ImmutableList<AppUpdateNotes>,
    /** The release's APKs by flavor and ABI. */
    val files: Map<UpdateTarget, AppUpdateFile>,
)

/** Which builds and phones an APK is for: a flavor (`foss`, `gms`) and an ABI, or [UNIVERSAL] for all of them. */
internal data class UpdateTarget(
    val flavor: String,
    val abi: String,
) {
    /** The only name `docs/RELEASE.md` gives this APK in the release [versionName]. */
    fun fileName(versionName: String): String {
        val suffix = if (flavor == FOSS) "" else "-$flavor"
        return "pingogram-$versionName-$abi$suffix.apk"
    }

    companion object {
        const val UNIVERSAL = "universal"
        private const val FOSS = "foss"
        private val FLAVORS = listOf(FOSS, "gms")
        private val ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", UNIVERSAL)

        /** Every APK a release has. */
        val ALL: Set<UpdateTarget> = FLAVORS.flatMap { flavor -> ABIS.map { UpdateTarget(flavor, it) } }.toSet()
    }
}
