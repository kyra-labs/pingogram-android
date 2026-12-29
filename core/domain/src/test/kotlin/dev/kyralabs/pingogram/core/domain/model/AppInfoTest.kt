package dev.kyralabs.pingogram.core.domain.model

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Whose installs Pingogram updates itself, and whose another app looks after. */
class AppInfoTest {
    private fun installedBy(installer: String?) = AppInfo(versionName = "2.10.0", installer = installer)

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
        listOf("com.android.vending", "com.huawei.appmarket", "com.sec.android.app.samsungapps").forEach {
            assertTrue(installedBy(it).isUpdatedByAnotherApp, it)
        }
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
