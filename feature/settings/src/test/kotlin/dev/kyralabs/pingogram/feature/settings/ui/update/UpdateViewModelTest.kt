package dev.kyralabs.pingogram.feature.settings.ui.update

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.domain.model.AppInfo
import dev.kyralabs.pingogram.core.domain.model.AppUpdateCheck
import dev.kyralabs.pingogram.core.domain.model.AppUpdateDownload
import dev.kyralabs.pingogram.core.domain.model.AppUpdateDownloadResult
import dev.kyralabs.pingogram.core.domain.model.AppUpdateInstall
import dev.kyralabs.pingogram.core.domain.model.AppUpdateStatus
import dev.kyralabs.pingogram.core.domain.model.Proxy
import dev.kyralabs.pingogram.core.domain.model.ProxyType
import dev.kyralabs.pingogram.core.domain.model.SavedProxy
import dev.kyralabs.pingogram.core.testing.FakeAppUpdateDownloads
import dev.kyralabs.pingogram.core.testing.FakeAppUpdateInstaller
import dev.kyralabs.pingogram.core.testing.FakeAppUpdateRepository
import dev.kyralabs.pingogram.core.testing.FakeProxyRepository
import dev.kyralabs.pingogram.core.testing.sampleAppUpdate
import dev.kyralabs.pingogram.feature.settings.ui.testTimeFormats
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant

/** What the Update page shows of the check, the download and the installation, and what its actions start. */
@OptIn(ExperimentalCoroutinesApi::class)
class UpdateViewModelTest {
    private val now = Instant.parse("2027-01-05T09:41:00Z")
    private val updates = FakeAppUpdateRepository()
    private val downloads = FakeAppUpdateDownloads()
    private val installer = FakeAppUpdateInstaller()
    private var proxies = FakeProxyRepository()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(): UpdateViewModel {
        val times = testTimeFormats(now, uses24HourClock = true)
        val viewModel = UpdateViewModel(AppInfo("2.9.1"), updates, downloads, installer, proxies, times)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        runCurrent()
        return viewModel
    }

    private fun TestScope.send(
        viewModel: UpdateViewModel,
        event: UpdateEvent,
    ) {
        viewModel.onEvent(event)
        runCurrent()
    }

    private val UpdateViewModel.content get() = uiState.value.content
    private val UpdateViewModel.step get() = (content as UpdateContent.Found).step

    /** An update a check found a while ago. */
    private fun found(ago: Duration = Duration.ofHours(1)) {
        updates.status.value = AppUpdateStatus(lastCheckedAt = now - ago, update = sampleAppUpdate)
    }

    @Test
    fun `it looks for an update as it opens, and says so meanwhile`() =
        runTest {
            val answer = CompletableDeferred<AppUpdateCheck>()
            updates.onCheck = { answer.await() }
            val viewModel = viewModel()
            assertEquals(UpdateContent.Checking, viewModel.content)

            // Another tap changes nothing while it runs.
            send(viewModel, UpdateEvent.Check)
            assertEquals(1, updates.checks)

            updates.status.update { it.copy(lastCheckedAt = now) }
            answer.complete(AppUpdateCheck.Done)
            runCurrent()
            assertEquals(UpdateContent.UpToDate, viewModel.content)
            assertEquals(LastChecked("09:41", isToday = true), viewModel.uiState.value.lastChecked)
        }

    @Test
    fun `an update found in the last day shows at once, an older one is checked again`() =
        runTest {
            found()
            assertEquals(UpdateContent.Found(sampleAppUpdate, UpdateStep.Available), viewModel().content)
            assertEquals(0, updates.checks)

            found(ago = Duration.ofDays(1))
            assertEquals(UpdateContent.Found(sampleAppUpdate, UpdateStep.Available), viewModel().content)
            assertEquals(1, updates.checks)
        }

    @Test
    fun `a failed check says why, and can be repeated`() =
        runTest {
            updates.onCheck = { AppUpdateCheck.NoConnection }
            val viewModel = viewModel()
            assertEquals(UpdateContent.CheckFailed(isConnectionLost = true), viewModel.content)

            updates.onCheck = { AppUpdateCheck.Failed }
            send(viewModel, UpdateEvent.Check)
            assertEquals(UpdateContent.CheckFailed(isConnectionLost = false), viewModel.content)

            updates.onCheck = {
                found()
                AppUpdateCheck.Done
            }
            send(viewModel, UpdateEvent.Check)
            assertEquals(UpdateStep.Available, viewModel.step)
        }

    @Test
    fun `it follows the download, which the user starts and stops`() =
        runTest {
            found()
            val viewModel = viewModel()

            send(viewModel, UpdateEvent.Download)
            downloads.state.value = AppUpdateDownload.Running(5)
            runCurrent()
            assertEquals(UpdateStep.Downloading(5), viewModel.step)
            downloads.state.value = AppUpdateDownload.Waiting(7)
            runCurrent()
            assertEquals(UpdateStep.Waiting(7), viewModel.step)
            send(viewModel, UpdateEvent.CancelDownload)
            assertEquals(listOf("start 2.10.0", "cancel 2.10.0"), downloads.calls)

            val problems =
                mapOf(
                    AppUpdateDownloadResult.NoConnection to UpdateProblem.NoConnection,
                    AppUpdateDownloadResult.NoRoom to UpdateProblem.NoRoom,
                    AppUpdateDownloadResult.NotGenuine to UpdateProblem.NotGenuine,
                )
            problems.forEach { (reason, problem) ->
                downloads.state.value = AppUpdateDownload.Failed(reason, 7)
                runCurrent()
                assertEquals(UpdateStep.Failed(problem, 7), viewModel.step)
            }
        }

    @Test
    fun `without Android's permission it asks for that first, and looks again on return`() =
        runTest {
            found()
            downloads.state.value = AppUpdateDownload.Ready(54)
            installer.allowed = false
            val viewModel = viewModel()
            assertEquals(UpdateStep.NotAllowed, viewModel.step)

            installer.allowed = true
            send(viewModel, UpdateEvent.Resumed)
            assertEquals(UpdateStep.Ready(isInCall = false), viewModel.step)
        }

    @Test
    fun `it installs, and offers Android's installer when that fails`() =
        runTest {
            found()
            downloads.state.value = AppUpdateDownload.Ready(54)
            val viewModel = viewModel()

            send(viewModel, UpdateEvent.Install)
            assertEquals(listOf("2.10.0"), installer.installed)
            assertEquals(UpdateStep.Installing, viewModel.step)

            // The user declined Android's question.
            installer.state.value = AppUpdateInstall.Idle
            runCurrent()
            assertEquals(UpdateStep.Ready(isInCall = false), viewModel.step)

            installer.state.value = AppUpdateInstall.Failed
            runCurrent()
            assertEquals(UpdateStep.Failed(UpdateProblem.NotInstalled, 54), viewModel.step)
            viewModel.effects.test {
                send(viewModel, UpdateEvent.OpenInstaller)
                assertEquals(listOf("2.10.0"), installer.opened)
                expectNoEvents()

                installer.opensInstaller = false
                send(viewModel, UpdateEvent.OpenInstaller)
                assertEquals(UpdateEffect.InstallerNotOpened, awaitItem())
            }
        }

    @Test
    fun `a call keeps it from installing, by Android's installer too`() =
        runTest {
            found()
            downloads.state.value = AppUpdateDownload.Ready(54)
            installer.isInCall.value = true
            val viewModel = viewModel()

            assertEquals(UpdateStep.Ready(isInCall = true), viewModel.step)

            installer.state.value = AppUpdateInstall.Failed
            runCurrent()
            assertEquals(UpdateStep.Ready(isInCall = true), viewModel.step)

            installer.isInCall.value = false
            runCurrent()
            assertEquals(UpdateStep.Failed(UpdateProblem.NotInstalled, 54), viewModel.step)
        }

    @Test
    fun `the switch, the proxy and the release notes`() =
        runTest {
            val viewModel = viewModel()
            assertTrue(viewModel.uiState.value.checksDaily)
            send(viewModel, UpdateEvent.SetChecksDaily(false))
            assertFalse(viewModel.uiState.value.checksDaily)
            assertFalse(viewModel.uiState.value.isProxyOn)

            viewModel.effects.test {
                send(viewModel, UpdateEvent.OpenReleaseNotes)
                assertEquals(
                    UpdateEffect.OpenUrl("https://github.com/kyra-labs/pingogram-android/releases/tag/v2.9.1"),
                    awaitItem(),
                )
            }

            val proxy = Proxy("example.org", 443, ProxyType.Mtproto("00"))
            proxies =
                FakeProxyRepository(listOf(SavedProxy(1, proxy, isEnabled = true, lastUsedDate = 0, name = "")))
            assertTrue(viewModel().uiState.value.isProxyOn)
        }
}
