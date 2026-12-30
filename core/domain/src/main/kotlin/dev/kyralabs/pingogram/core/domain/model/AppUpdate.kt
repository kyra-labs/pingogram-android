package dev.kyralabs.pingogram.core.domain.model

import kotlinx.collections.immutable.ImmutableList
import java.time.LocalDate

/**
 * A newer version of Pingogram that this phone can install from GitHub (`docs/adr/0056-in-app-updater.md`).
 *
 * @property versionName the version people see, e.g. `2.10.0`.
 * @property versionCode its base version code, as [AppInfo.versionCode].
 * @property date the day it was released, or null when the release names none.
 * @property notes what changed, in the order the page shows it; English, shown as plain text.
 * @property file the one file of the release that fits this build and phone.
 */
data class AppUpdate(
    val versionName: String,
    val versionCode: Long,
    val date: LocalDate?,
    val notes: ImmutableList<AppUpdateNotes>,
    val file: AppUpdateFile,
)

/** The changes of one [kind] in an [AppUpdate], never empty. */
data class AppUpdateNotes(
    val kind: AppUpdateNoteKind,
    val items: ImmutableList<String>,
)

/** The kinds of change an update names, in the order they show. */
enum class AppUpdateNoteKind { Added, Changed, Fixed }

/** The APK of an [AppUpdate]: its [name] in the release, its [size] in bytes and its SHA-256 in lowercase hex. */
data class AppUpdateFile(
    val name: String,
    val size: Long,
    val sha256: String,
)
