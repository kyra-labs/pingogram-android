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
        assertEquals(AboutUiState(versionName = "1.2.3"), viewModel.uiState.value)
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
    fun `check for updates shows for a build installed from a file or GitHub`() {
        val fromFile = AboutViewModel(AppInfo(versionName = "1.2.3", installer = null))
        val fromBrowser = AboutViewModel(AppInfo(versionName = "1.2.3", installer = "com.android.chrome"))

        assertTrue(fromFile.uiState.value.showsCheckForUpdates)
        assertTrue(fromBrowser.uiState.value.showsCheckForUpdates)
    }

    @Test
    fun `check for updates hides for a build installed from Google Play, AppGallery or Galaxy Store`() {
        for (store in listOf("com.android.vending", "com.huawei.appmarket", "com.sec.android.app.samsungapps")) {
            val viewModel = AboutViewModel(AppInfo(versionName = "1.2.3", installer = store))

            assertFalse(viewModel.uiState.value.showsCheckForUpdates, store)
        }
    }

    @Test
    fun `Support Pingogram shows in a build that names its address and opens it in the browser`() =
        runTest {
            val viewModel = AboutViewModel(AppInfo(versionName = "1.2.3", supportUrl = SUPPORT_URL))

            assertTrue(viewModel.uiState.value.showsSupport)
            viewModel.effects.test {
                viewModel.onEvent(AboutEvent.OpenSupport)

                assertEquals(AboutEffect.OpenUrl("https://buymeacoffee.com/kyralabs"), awaitItem())
            }
        }

    @Test
    fun `a build without the address neither shows Support Pingogram nor opens anything for it`() =
        runTest {
            assertFalse(viewModel.uiState.value.showsSupport)
            viewModel.effects.test {
                viewModel.onEvent(AboutEvent.OpenSupport)

                expectNoEvents()
            }
        }

    @Test
    fun `Support Pingogram hides for a build an app store installed, even one that names the address`() =
        runTest {
            for (store in listOf("com.android.vending", "com.huawei.appmarket", "com.sec.android.app.samsungapps")) {
                val viewModel =
                    AboutViewModel(AppInfo(versionName = "1.2.3", installer = store, supportUrl = SUPPORT_URL))

                assertFalse(viewModel.uiState.value.showsSupport, store)
                viewModel.effects.test {
                    viewModel.onEvent(AboutEvent.OpenSupport)

                    expectNoEvents()
                }
            }
        }

    @Test
    fun `the Contributors row is the route's to open, not a link`() =
        runTest {
            viewModel.effects.test {
                viewModel.onEvent(AboutEvent.OpenContributors)

                expectNoEvents()
            }
        }

    private companion object {
        const val SUPPORT_URL = "https://buymeacoffee.com/kyralabs"
    }
}
