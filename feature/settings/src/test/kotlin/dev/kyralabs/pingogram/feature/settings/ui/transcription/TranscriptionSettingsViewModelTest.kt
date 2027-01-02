package dev.kyralabs.pingogram.feature.settings.ui.transcription

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.LanguageDownload
import dev.kyralabs.pingogram.core.domain.model.NetworkStatus
import dev.kyralabs.pingogram.core.domain.model.TranscriptionLanguages
import dev.kyralabs.pingogram.core.testing.FakeDeviceLanguageDetector
import dev.kyralabs.pingogram.core.testing.FakeNetworkRepository
import dev.kyralabs.pingogram.core.testing.FakeTranscriptionSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeVoiceTranscriber
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.flowOf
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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * The page of voice message transcription: the switch, the recognizer's languages and their downloads, and a device
 * without one.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TranscriptionSettingsViewModelTest {
    private val settings = FakeTranscriptionSettingsRepository()
    private val transcriber =
        FakeVoiceTranscriber(
            languages =
                TranscriptionLanguages(
                    ready = persistentListOf("en-IN", "hi-IN"),
                    pending = persistentListOf("de-DE"),
                    notDownloaded = persistentListOf("ta-IN", "en-IN"),
                ),
        )

    private val phone = FakeDeviceLanguageDetector()
    private val network = FakeNetworkRepository()
    private val online = network.networkStatus.value

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(): TranscriptionSettingsViewModel {
        val viewModel = TranscriptionSettingsViewModel(settings, transcriber, phone, network)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        comeToFront(viewModel)
        return viewModel
    }

    private fun TestScope.comeToFront(viewModel: TranscriptionSettingsViewModel) {
        viewModel.onEvent(TranscriptionSettingsEvent.CameToFront)
        runCurrent()
    }

    private fun TestScope.connection(status: NetworkStatus) {
        network.networkStatus.value = status
        runCurrent()
    }

    /** What Android tells of a download. */
    private val news = Channel<LanguageDownload>(Channel.UNLIMITED)

    /** The page after a tap on Tamil, which is not on the device. */
    private fun TestScope.downloading(): TranscriptionSettingsViewModel {
        transcriber.downloads = { news.consumeAsFlow() }
        return viewModel().also {
            it.onEvent(TranscriptionSettingsEvent.Download(TAMIL))
            runCurrent()
        }
    }

    private fun TestScope.tell(download: LanguageDownload) {
        news.trySend(download)
        runCurrent()
    }

    private fun TranscriptionSettingsViewModel.stateOf(tag: String): LanguageState? =
        (uiState.value as TranscriptionSettingsUiState.Content).languages?.single { it.tag == tag }?.state

    @Test
    fun `shows the switch and the languages, ready first`() =
        runTest {
            val state = viewModel().uiState.value

            assertEquals(
                TranscriptionSettingsUiState.Content(
                    automatic = false,
                    languages =
                        persistentListOf(
                            TranscriptionLanguage("en-IN", LanguageState.Ready),
                            TranscriptionLanguage("hi-IN", LanguageState.Ready),
                            TranscriptionLanguage("de-DE", LanguageState.Waiting),
                            TranscriptionLanguage("ta-IN", LanguageState.NotDownloaded),
                        ),
                ),
                state,
            )
        }

    @Test
    fun `the phone's languages come first among those to download, then the others by name`() =
        runTest {
            phone.preferred = listOf("en-IN", TAMIL)
            transcriber.languages =
                TranscriptionLanguages(
                    ready = persistentListOf("en-IN"),
                    notDownloaded = persistentListOf("sv-SE", "hi-IN", TAMIL, "de-DE"),
                )

            val state = viewModel().uiState.value as TranscriptionSettingsUiState.Content

            assertEquals(listOf("en-IN", TAMIL, "de-DE", "hi-IN", "sv-SE"), state.languages?.map { it.tag })
        }

    @Test
    fun `turning automatic transcription on saves it`() =
        runTest {
            val viewModel = viewModel()

            viewModel.onEvent(TranscriptionSettingsEvent.SetAutomatic(true))
            runCurrent()

            assertTrue(settings.settings.value.automatic)
            assertEquals(true, (viewModel.uiState.value as TranscriptionSettingsUiState.Content).automatic)
        }

    @Test
    fun `a setting that cannot be saved is a snackbar`() =
        runTest {
            settings.failure = DomainError.Unknown(0, "disk full")
            val viewModel = viewModel()

            viewModel.effects.test {
                viewModel.onEvent(TranscriptionSettingsEvent.SetAutomatic(true))
                runCurrent()
                assertEquals(TranscriptionSettingsEffect.ShowError(DomainError.Unknown(0, "disk full")), awaitItem())
            }
        }

    @Test
    fun `a tap downloads a language, up to ready`() =
        runTest {
            val viewModel = downloading()

            assertEquals(listOf(TAMIL), transcriber.requested)
            assertEquals(LanguageState.Asking, viewModel.stateOf(TAMIL))

            tell(LanguageDownload.Requested)
            assertEquals(LanguageState.Requested, viewModel.stateOf(TAMIL))

            tell(LanguageDownload.Downloading(percent = 40))
            assertEquals(LanguageState.Downloading(percent = 40), viewModel.stateOf(TAMIL))

            tell(LanguageDownload.Ready)
            assertEquals(LanguageState.Ready, viewModel.stateOf(TAMIL))
        }

    @Test
    fun `a failed download says so until it is tried again`() =
        runTest {
            val viewModel = downloading()
            tell(LanguageDownload.Failed)
            comeToFront(viewModel)

            assertEquals(LanguageState.Failed, viewModel.stateOf(TAMIL))

            transcriber.downloads = { flowOf(LanguageDownload.Scheduled) }
            viewModel.onEvent(TranscriptionSettingsEvent.Download(TAMIL))
            runCurrent()

            assertEquals(listOf(TAMIL, TAMIL), transcriber.requested)
            assertEquals(LanguageState.Waiting, viewModel.stateOf(TAMIL))
        }

    @Test
    fun `without news of a download, the languages are asked for when the page comes back`() =
        runTest {
            val viewModel = downloading()
            tell(LanguageDownload.Scheduled)
            news.close()
            transcriber.languages = TranscriptionLanguages(ready = persistentListOf(TAMIL))
            runCurrent()

            assertEquals(LanguageState.Waiting, viewModel.stateOf(TAMIL))

            comeToFront(viewModel)

            assertEquals(LanguageState.Ready, viewModel.stateOf(TAMIL))
        }

    @Test
    fun `a download Android no longer lists can be asked for again`() =
        runTest {
            val viewModel = downloading()
            tell(LanguageDownload.Scheduled)
            news.close()

            comeToFront(viewModel)

            assertEquals(LanguageState.NotDownloaded, viewModel.stateOf(TAMIL))
        }

    @Test
    fun `a downloaded language that Android lost again can be downloaded once more`() =
        runTest {
            val viewModel = downloading()
            tell(LanguageDownload.Ready)

            comeToFront(viewModel)

            assertEquals(LanguageState.NotDownloaded, viewModel.stateOf(TAMIL))
        }

    @Test
    fun `a request Android has not begun stays one, and its news is still heard`() =
        runTest {
            val viewModel = downloading()
            tell(LanguageDownload.Requested)

            comeToFront(viewModel)
            assertEquals(LanguageState.Requested, viewModel.stateOf(TAMIL))

            tell(LanguageDownload.Downloading(percent = 1))
            assertEquals(LanguageState.Downloading(percent = 1), viewModel.stateOf(TAMIL))
        }

    @Test
    fun `the page opened again shows a download Android still means to do, without asking for it`() =
        runTest {
            downloading()
            transcriber.languages = TranscriptionLanguages(pending = persistentListOf(TAMIL))

            assertEquals(LanguageState.Waiting, viewModel().stateOf(TAMIL))
            assertEquals(listOf(TAMIL), transcriber.requested)
        }

    @Test
    fun `a download put off in the middle waits`() =
        runTest {
            val viewModel = downloading()
            tell(LanguageDownload.Downloading(percent = 40))
            tell(LanguageDownload.Scheduled)

            assertEquals(LanguageState.Waiting, viewModel.stateOf(TAMIL))
        }

    @Test
    fun `a tap on a language that waits asks Android again, and it is ready where it arrived meanwhile`() =
        runTest {
            transcriber.languages = TranscriptionLanguages(pending = persistentListOf(TAMIL))
            val viewModel = downloading()
            assertEquals(LanguageState.Asking, viewModel.stateOf(TAMIL))
            // Android's own question covered the page.
            comeToFront(viewModel)
            assertEquals(LanguageState.Asking, viewModel.stateOf(TAMIL))

            tell(LanguageDownload.Ready)

            assertEquals(LanguageState.Ready, viewModel.stateOf(TAMIL))
            assertEquals(listOf(TAMIL), transcriber.requested)
        }

    @Test
    fun `the languages are asked for once when the connection comes back, and no download is`() =
        runTest {
            network.networkStatus.value = NetworkStatus.Offline
            transcriber.languages = TranscriptionLanguages(pending = persistentListOf(TAMIL))
            val viewModel = viewModel()
            assertEquals(true, (viewModel.uiState.value as TranscriptionSettingsUiState.Content).isOffline)
            assertEquals(1, transcriber.languagesAsked)

            transcriber.languages = TranscriptionLanguages(ready = persistentListOf(TAMIL))
            connection(online)
            connection(online.copy(isMetered = true))

            assertEquals(false, (viewModel.uiState.value as TranscriptionSettingsUiState.Content).isOffline)
            assertEquals(LanguageState.Ready, viewModel.stateOf(TAMIL))
            assertEquals(2, transcriber.languagesAsked)
            assertEquals(emptyList<String>(), transcriber.requested)
        }

    @Test
    fun `a connection that comes back while the page is covered asks for nothing`() =
        runTest {
            val viewModel = viewModel()
            viewModel.onEvent(TranscriptionSettingsEvent.LeftFront)
            connection(NetworkStatus.Offline)
            connection(online)
            assertEquals(1, transcriber.languagesAsked)

            comeToFront(viewModel)
            assertEquals(2, transcriber.languagesAsked)
        }

    @Test
    fun `a device that cannot transcribe says so`() =
        runTest {
            transcriber.isAvailable = false

            assertEquals(TranscriptionSettingsUiState.Unavailable, viewModel().uiState.value)
        }

    private companion object {
        const val TAMIL = "ta-IN"
    }
}
