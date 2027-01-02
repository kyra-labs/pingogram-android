package dev.kyralabs.pingogram.feature.settings.ui.transcription

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import dev.kyralabs.pingogram.core.domain.model.NetworkStatus
import dev.kyralabs.pingogram.core.domain.model.TranscriptionLanguages
import dev.kyralabs.pingogram.core.testing.FakeDeviceLanguageDetector
import dev.kyralabs.pingogram.core.testing.FakeNetworkRepository
import dev.kyralabs.pingogram.core.testing.FakeTranscriptionSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeVoiceTranscriber
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The speech languages of the transcription page: what a tap on each does and what screen readers hear of it, and the
 * languages asked for again when the page comes back to the front.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class TranscriptionSettingsScreenTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun string(
        @StringRes id: Int,
    ) = RuntimeEnvironment.getApplication().getString(id)

    private fun row(language: String) = composeRule.onNodeWithText(language).performScrollTo()

    private fun SemanticsNodeInteraction.assertTapIsCalled(label: String) =
        assert(
            SemanticsMatcher("a tap is called $label") {
                it.config.getOrNull(SemanticsActions.OnClick)?.label == label
            },
        )

    @Test
    fun `a tap downloads a language that is not on the device, and says so to screen readers`() {
        val events = mutableListOf<TranscriptionSettingsEvent>()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                TranscriptionSettingsScreen(
                    TranscriptionSettingsPreviewData.content,
                    onEvent = { events += it },
                    onBack = {},
                )
            }
        }

        row("English (India)").assertHasNoClickAction()
        row("Tamil (India)")
            .assert(hasText(string(R.string.settings_transcription_language_not_downloaded)))
            .assertTapIsCalled(string(R.string.settings_transcription_language_download))
            .performClick()

        assertEquals(listOf(TranscriptionSettingsEvent.Download("ta-IN")), events)
    }

    @Test
    fun `every download can be asked for again but one being asked for or under way`() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                TranscriptionSettingsScreen(TranscriptionSettingsPreviewData.downloads, onEvent = {}, onBack = {})
            }
        }

        row("Hindi (India)").assertIsNotEnabled()
        row("German (Germany)").assertIsNotEnabled()
        row("Japanese (Japan)")
            .assert(hasText(string(R.string.settings_transcription_language_waiting)))
            .assertTapIsCalled(string(R.string.settings_transcription_language_check))
        row("Tamil (India)").assertTapIsCalled(string(R.string.settings_retry))
        row("French (France)").assertTapIsCalled(string(R.string.settings_retry))
    }

    @Test
    fun `screen readers hear that a download begins, not each percentage`() {
        var state by mutableStateOf<LanguageState>(LanguageState.Asking)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                val languages = persistentListOf(TranscriptionLanguage("hi-IN", state))
                TranscriptionSettingsScreen(
                    TranscriptionSettingsUiState.Content(automatic = false, languages = languages),
                    onEvent = {},
                    onBack = {},
                )
            }
        }
        val isHeard = SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)
        row("Hindi (India)").assert(isHeard)

        state = LanguageState.Downloading(percent = 1)
        row("Hindi (India)").assert(isHeard)

        state = LanguageState.Downloading(percent = 2)
        row("Hindi (India)").assert(isHeard.not())

        state = LanguageState.Ready
        row("Hindi (India)").assert(isHeard)
    }

    @Test
    fun `without a connection a waiting download says so, until it is back`() {
        val network = FakeNetworkRepository()
        val online = network.networkStatus.value
        val transcriber = FakeVoiceTranscriber(languages = TranscriptionLanguages(pending = persistentListOf("hi-IN")))
        setPage(transcriber, network)

        network.networkStatus.value = NetworkStatus.Offline
        row("Hindi (India)")
            .assert(hasText(string(R.string.settings_transcription_language_offline)))
            .assertTapIsCalled(string(R.string.settings_retry))

        network.networkStatus.value = online
        row("Hindi (India)").assert(hasText(string(R.string.settings_transcription_language_waiting)))
        assertEquals(2, transcriber.languagesAsked)
    }

    @Test
    fun `the languages are asked for again when the page comes back to the front`() {
        val transcriber = FakeVoiceTranscriber(languages = TranscriptionLanguages(pending = persistentListOf("hi-IN")))
        setPage(transcriber, FakeNetworkRepository())
        row("Hindi (India)").assert(hasText(string(R.string.settings_transcription_language_waiting)))

        transcriber.languages = TranscriptionLanguages(ready = persistentListOf("hi-IN"))
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        row("Hindi (India)").assert(hasText(string(R.string.settings_transcription_language_ready)))
    }

    private fun setPage(
        transcriber: FakeVoiceTranscriber,
        network: FakeNetworkRepository,
    ) {
        val settings = FakeTranscriptionSettingsRepository()
        val viewModel = TranscriptionSettingsViewModel(settings, transcriber, FakeDeviceLanguageDetector(), network)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) { TranscriptionSettingsRoute(onBack = {}, viewModel = viewModel) }
        }
    }
}
