package dev.kyralabs.pingogram.feature.settings.ui

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.domain.model.AppInfo
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AboutViewModelTest {
    private val viewModel = AboutViewModel(AppInfo(versionName = "1.2.3"))

    @Test
    fun `shows the app's version`() {
        assertEquals("1.2.3", viewModel.uiState.value.versionName)
    }

    @Test
    fun `the source code row opens the GitHub repository`() =
        runTest {
            viewModel.effects.test {
                viewModel.onEvent(AboutEvent.OpenSourceCode)

                assertEquals(AboutEffect.OpenUrl("https://github.com/kyra-labs/pingogram-android"), awaitItem())
            }
        }

    @Test
    fun `the privacy policy row opens Pingogram's privacy policy`() =
        runTest {
            viewModel.effects.test {
                viewModel.onEvent(AboutEvent.OpenPrivacyPolicy)

                assertEquals(AboutEffect.OpenUrl("https://pingogram.kyralabs.dev/privacy/"), awaitItem())
            }
        }

    @Test
    fun `what's new opens this version's release and check for updates the latest one, in the browser`() =
        runTest {
            viewModel.effects.test {
                viewModel.onEvent(AboutEvent.OpenReleaseNotes)
                viewModel.onEvent(AboutEvent.OpenLatestRelease)

                assertEquals(
                    AboutEffect.OpenUrl("https://github.com/kyra-labs/pingogram-android/releases/tag/v1.2.3"),
                    awaitItem(),
                )
                assertEquals(
                    AboutEffect.OpenUrl("https://github.com/kyra-labs/pingogram-android/releases/latest"),
                    awaitItem(),
                )
            }
        }

    @Test
    fun `check for updates shows for a build with the updater, installed by hand or by Obtainium`() {
        for (installer in listOf(null, "com.android.chrome", "dev.imranr.obtainium")) {
            assertTrue(showsCheckForUpdates(installer, holdsUpdater = true), "$installer")
        }
    }

    @Test
    fun `check for updates hides for a build installed from Google Play, AppGallery or Galaxy Store`() {
        for (store in STORES) assertFalse(showsCheckForUpdates(store, holdsUpdater = true), store)
    }

    @Test
    fun `check for updates hides for a build without the updater, installed by hand, by adb or by a store`() {
        for (installer in listOf(null, "com.google.android.packageinstaller", "com.android.shell") + STORES) {
            assertFalse(showsCheckForUpdates(installer, holdsUpdater = false), "$installer")
        }
    }

    private fun showsCheckForUpdates(
        installer: String?,
        holdsUpdater: Boolean,
    ): Boolean =
        AboutViewModel(AppInfo(versionName = "1.2.3", installer = installer, holdsUpdater = holdsUpdater))
            .uiState.value.showsCheckForUpdates

    private companion object {
        val STORES = listOf("com.android.vending", "com.huawei.appmarket", "com.sec.android.app.samsungapps")
    }
}
