package dev.kyralabs.pingogram.core.domain.model

/**
 * What the app knows about its own build, for About (`REQUIREMENTS.md` FR-S1) and the feedback report. `:app` provides
 * it from its `BuildConfig`, so features show it without depending on `:app`.
 *
 * @property versionName the version people see, e.g. `0.3.0` (`docs/RELEASE.md`: the tag without `v`).
 * @property versionCode the build's version code (`docs/RELEASE.md`), which tells the ABI split apart.
 * @property flavor `foss` or `gms` (`docs/ARCHITECTURE.md`, Build & modules).
 * @property isDebug a debug build.
 * @property installer the package of the app that installed Pingogram (Android's install source), or null when
 *   Android names none (installed from a file, or by `adb`).
 * @property updateOwner the package of the app that Android 14 and later lets update Pingogram without asking, or null
 *   when there is none or it is Pingogram itself.
 * @property supportUrl where About's "Support Pingogram" goes, or null in a build without that row: every build but
 *   the APKs from GitHub (`docs/PLAY_STORE.md` §1, Donations).
 */
data class AppInfo(
    val versionName: String,
    val versionCode: Long = 0,
    val flavor: String = "",
    val isDebug: Boolean = false,
    val installer: String? = null,
    val updateOwner: String? = null,
    val supportUrl: String? = null,
) {
    /**
     * Installed from an app store that updates Pingogram by itself: Google Play, Huawei AppGallery or Samsung's Galaxy
     * Store (`docs/STORES.md`). About then leaves out "Check for updates", which points at GitHub's releases.
     */
    val isFromAppStore: Boolean get() = installer in APP_STORES

    /**
     * Another app looks after Pingogram's updates: an app store, the update owner, or an app that updates what it
     * installed from GitHub or a repository. Pingogram then neither looks for updates nor installs any
     * (`docs/adr/0056-in-app-updater.md`). A browser or a file manager installs once and does not count.
     */
    val isUpdatedByAnotherApp: Boolean get() = isFromAppStore || updateOwner != null || installer in UPDATERS

    private companion object {
        val APP_STORES =
            setOf(
                // Google Play.
                "com.android.vending",
                // Huawei AppGallery.
                "com.huawei.appmarket",
                // Samsung Galaxy Store.
                "com.sec.android.app.samsungapps",
            )

        /** Each name read in the project's own build files (2026-12-29), with the variants it publishes. */
        val UPDATERS =
            setOf(
                // Obtainium, from GitHub and from F-Droid.
                "dev.imranr.obtainium",
                "dev.imranr.obtainium.fdroid",
                // F-Droid, and its privileged extension, which installs for it on some systems in its own name.
                "org.fdroid.fdroid",
                "org.fdroid.fdroid.nightly",
                "org.fdroid.fdroid.privileged",
                // F-Droid Basic.
                "org.fdroid.basic",
                "org.fdroid.basic.nightly",
                // Droid-ify.
                "com.looker.droidify",
                // Neo Store.
                "com.machiav3lli.fdroid",
                "com.machiav3lli.fdroid.neo",
                // Aurora Store.
                "com.aurora.store",
                "com.aurora.store.nightly",
                "com.aurora.store.tv",
                // Accrescent.
                "app.accrescent.client",
            )
    }
}
