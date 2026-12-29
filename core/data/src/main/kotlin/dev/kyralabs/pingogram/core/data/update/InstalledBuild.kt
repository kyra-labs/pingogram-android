package dev.kyralabs.pingogram.core.data.update

import dev.kyralabs.pingogram.core.domain.model.AppUpdate

/**
 * The installed app and the phone it runs on, which decide what an update offers.
 *
 * @property versionCode the base version code, without the ABI's digit.
 * @property abis the phone's ABIs, the preferred one first.
 */
internal data class InstalledBuild(
    val versionCode: Long,
    val flavor: String,
    val sdk: Int,
    val abis: List<String>,
)

/** Whether this release is newer than [build] and runs on its phone. */
internal fun UpdateManifest.isNewerFor(build: InstalledBuild): Boolean =
    versionCode > build.versionCode && minSdk <= build.sdk

/**
 * Whose file in this release [build] gets: its flavor's for the phone's preferred ABI that has one, else the universal
 * one. Null when the release has neither.
 */
internal fun UpdateManifest.targetFor(build: InstalledBuild): UpdateTarget? =
    (build.abis + UpdateTarget.UNIVERSAL).map { abi -> UpdateTarget(build.flavor, abi) }.firstOrNull { it in files }

/** This release as an update for [build]; null when it has no file for it. */
internal fun UpdateManifest.updateFor(build: InstalledBuild): AppUpdate? =
    targetFor(build)?.let { AppUpdate(versionName, versionCode, date, notes, files.getValue(it)) }
