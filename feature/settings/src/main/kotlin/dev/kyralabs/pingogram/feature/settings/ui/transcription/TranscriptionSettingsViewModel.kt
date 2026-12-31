package dev.kyralabs.pingogram.feature.settings.ui.transcription

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.LanguageDownload
import dev.kyralabs.pingogram.core.domain.model.TranscriptionLanguages
import dev.kyralabs.pingogram.core.domain.repository.DeviceLanguageDetector
import dev.kyralabs.pingogram.core.domain.repository.TranscriptionSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.VoiceTranscriber
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/**
 * The page of voice message transcription (`docs/DESIGN_SYSTEM.md` §6 "Voice message transcription", the owner's board
 * 28d): whether the device can transcribe, "Transcribe voice messages automatically", and the speech languages of the
 * device's recognizer, which Android downloads when a tap asks for it. Android does not always tell how a download
 * goes, so the languages are asked for each time the page comes to the front, never in between.
 */
@HiltViewModel
class TranscriptionSettingsViewModel
    @Inject
    constructor(
        private val settings: TranscriptionSettingsRepository,
        private val transcriber: VoiceTranscriber,
        private val phone: DeviceLanguageDetector,
    ) : ViewModel() {
        private val effectChannel = Channel<TranscriptionSettingsEffect>(Channel.BUFFERED)
        val effects: Flow<TranscriptionSettingsEffect> = effectChannel.receiveAsFlow()

        /** The languages as Android last listed them, in the page's order; null before it did. */
        private val listed = MutableStateFlow<TranscriptionLanguages?>(null)
        private var listing: Job? = null

        /** What the downloads asked for here told since, by language. */
        private val news = MutableStateFlow(emptyMap<String, LanguageState>())
        private val downloads = mutableMapOf<String, Job>()

        val uiState: StateFlow<TranscriptionSettingsUiState> =
            combine(settings.settings, listed, news) { settings, languages, news ->
                if (!transcriber.isAvailable) {
                    TranscriptionSettingsUiState.Unavailable
                } else {
                    TranscriptionSettingsUiState.Content(
                        automatic = settings.automatic,
                        languages = languages?.let { languageRows(it, news) },
                    )
                }
            }.stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                TranscriptionSettingsUiState.Loading,
            )

        fun onEvent(event: TranscriptionSettingsEvent) {
            when (event) {
                is TranscriptionSettingsEvent.SetAutomatic -> {
                    viewModelScope.launch {
                        val saved = settings.setAutomatic(event.enabled)
                        if (saved is Outcome.Failure) {
                            effectChannel.trySend(
                                TranscriptionSettingsEffect.ShowError(saved.error),
                            )
                        }
                    }
                }

                TranscriptionSettingsEvent.CameToFront -> {
                    listLanguages()
                }

                is TranscriptionSettingsEvent.Download -> {
                    download(event.tag)
                }
            }
        }

        /** Asks Android for the languages; news from before that its answer contradicts goes. */
        private fun listLanguages() {
            if (!transcriber.isAvailable) return
            listing?.cancel()
            listing =
                viewModelScope.launch {
                    val before = news.value
                    val languages = transcriber.languages()
                    if (languages != null) {
                        news.update { now ->
                            now.filter { (tag, state) -> state != before[tag] || languages.agreesWith(tag, state) }
                        }
                    }
                    val inOrder = languages?.inPageOrder(userLanguages(), Locale.getDefault())
                    listed.update { inOrder ?: it ?: TranscriptionLanguages() }
                }
        }

        /** The languages Pingogram and the phone are set to. */
        private fun userLanguages(): List<String> =
            listOf(Locale.getDefault().toLanguageTag()) + phone.preferredLanguages()

        private fun download(tag: String) {
            downloads.remove(tag)?.cancel()
            news.update { it + (tag to LanguageState.Asking) }
            downloads[tag] =
                viewModelScope.launch {
                    transcriber.download(tag).collect { download ->
                        news.update { it + (tag to download.toState()) }
                    }
                }
        }

        private companion object {
            const val STOP_TIMEOUT_MILLIS = 5_000L
        }
    }

/**
 * The languages as rows, each with its [news] where there is some: ready first, then those Android is downloading, then
 * those it can download.
 */
private fun languageRows(
    languages: TranscriptionLanguages,
    news: Map<String, LanguageState>,
): ImmutableList<TranscriptionLanguage> =
    (
        languages.ready.map { TranscriptionLanguage(it, LanguageState.Ready) } +
            languages.downloading.map { TranscriptionLanguage(it, LanguageState.Downloading()) } +
            languages.notDownloaded.map { TranscriptionLanguage(it, LanguageState.NotDownloaded) }
    ).distinctBy { it.tag }
        .map { it.copy(state = news[it.tag] ?: it.state) }
        .toImmutableList()

/** Whether the language [tag] can be in [state], from a download's news, now that Android lists it here. */
private fun TranscriptionLanguages.agreesWith(
    tag: String,
    state: LanguageState,
): Boolean =
    when (state) {
        LanguageState.Ready -> tag in ready
        is LanguageState.Downloading -> tag in downloading
        else -> tag in notDownloaded && tag !in ready
    }

private fun LanguageDownload.toState(): LanguageState =
    when (this) {
        LanguageDownload.Requested -> LanguageState.Requested
        is LanguageDownload.Downloading -> LanguageState.Downloading(percent)
        LanguageDownload.Ready -> LanguageState.Ready
        LanguageDownload.Failed -> LanguageState.Failed
    }

/** What the transcription page shows. */
@Immutable
sealed interface TranscriptionSettingsUiState {
    /** Before the settings are read. */
    data object Loading : TranscriptionSettingsUiState

    /** Android before 13, or no on-device recognizer: the page says why, and offers nothing. */
    data object Unavailable : TranscriptionSettingsUiState

    /** The switch, and the recognizer's [languages] (null while it is asked). */
    data class Content(
        val automatic: Boolean,
        val languages: ImmutableList<TranscriptionLanguage>? = persistentListOf(),
    ) : TranscriptionSettingsUiState
}

/** A speech language of the recognizer, by its IETF BCP 47 [tag]. */
@Immutable
data class TranscriptionLanguage(
    val tag: String,
    val state: LanguageState,
)

/** Where a speech language stands on the device. */
@Immutable
sealed interface LanguageState {
    data object Ready : LanguageState

    /** A tap downloads it. */
    data object NotDownloaded : LanguageState

    /** Android is being asked to download it, and has not answered yet. */
    data object Asking : LanguageState

    /** Android was asked, but has not begun, as far as it tells: a tap asks again. */
    data object Requested : LanguageState

    /** Android downloads it: [percent] of it is there, null where Android does not say. */
    data class Downloading(
        val percent: Int? = null,
    ) : LanguageState

    /** Android refused or could not download it: a tap tries again. */
    data object Failed : LanguageState
}

/** What the user does on the transcription page. */
sealed interface TranscriptionSettingsEvent {
    /** "Transcribe voice messages automatically" turned on or off. */
    data class SetAutomatic(
        val enabled: Boolean,
    ) : TranscriptionSettingsEvent

    /** The page shows, also again after another page or app: the languages may have changed. */
    data object CameToFront : TranscriptionSettingsEvent

    /** A language that is not on the device was tapped: Android is asked to download it. */
    data class Download(
        val tag: String,
    ) : TranscriptionSettingsEvent
}

/** One-off effects of the transcription page. */
sealed interface TranscriptionSettingsEffect {
    /** The setting could not be saved: a snackbar. */
    data class ShowError(
        val error: DomainError,
    ) : TranscriptionSettingsEffect
}
