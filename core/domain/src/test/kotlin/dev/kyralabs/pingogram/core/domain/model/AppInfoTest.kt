package dev.kyralabs.pingogram.core.domain.model

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Whose installs Pingogram updates itself, whose another app looks after, and which builds offer updates at all. */
class AppInfoTest {
    private val stores = listOf("com.android.vending", "com.huawei.appmarket", "com.sec.android.app.samsungapps")

    private fun installedBy(
        installer: String?,
        holdsUpdater: Boolean = false,
    ) = AppInfo(versionName = "2.10.0", installer = installer, holdsUpdater = holdsUpdater)

    @Test
    fun `an install from a file, a browser, adb or Pingogram itself has nobody else to update it`() {
        val installers =
            listOf(
                null,
                "com.android.chrome",
                "org.mozilla.firefox",
                "com.google.android.packageinstaller",
                "com.google.android.documentsui",
                "com.android.shell",
                "dev.kyralabs.pingogram",
            )

        installers.forEach { assertFalse(installedBy(it).isUpdatedByAnotherApp, "$it") }
    }

    @Test
    fun `an app store looks after its installs`() {
        stores.forEach { assertTrue(installedBy(it).isUpdatedByAnotherApp, it) }
    }

    @Test
    fun `a build without the updater offers no updates, whoever installed it`() {
        val byHand = listOf(null, "com.google.android.packageinstaller", "com.android.chrome")
        val byAdb = "com.android.shell"
        val byAnUpdater = "dev.imranr.obtainium"

        (byHand + byAdb + byAnUpdater + stores).forEach { assertFalse(installedBy(it).offersUpdates, "$it") }
    }

    @Test
    fun `a build with the updater offers them, also where another updater looks after it, but not from a store`() {
        listOf(null, "com.google.android.packageinstaller", "com.android.shell", "dev.imranr.obtainium").forEach {
            assertTrue(installedBy(it, holdsUpdater = true).offersUpdates, "$it")
        }
        stores.forEach { assertFalse(installedBy(it, holdsUpdater = true).offersUpdates, it) }
    }

    @Test
    fun `so does an updater, which is no app store`() {
        val updaters =
            listOf(
                "dev.imranr.obtainium",
                "dev.imranr.obtainium.fdroid",
                "org.fdroid.fdroid",
                "org.fdroid.fdroid.privileged",
                "org.fdroid.basic",
                "com.looker.droidify",
                "com.machiav3lli.fdroid",
                "com.aurora.store",
                "app.accrescent.client",
            )

        updaters.forEach {
            assertTrue(installedBy(it).isUpdatedByAnotherApp, it)
            assertFalse(installedBy(it).isFromAppStore, it)
        }
    }

    @Test
    fun `the update owner counts, whoever installed it`() {
        val owned = AppInfo(versionName = "2.10.0", installer = "com.android.shell", updateOwner = "org.example.store")

        assertTrue(owned.isUpdatedByAnotherApp)
    }
}
