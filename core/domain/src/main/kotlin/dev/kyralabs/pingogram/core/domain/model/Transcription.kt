package dev.kyralabs.pingogram.core.domain.model

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * The text of a voice or round video message, recognized on the device (`docs/DESIGN_SYSTEM.md` §6 "Voice message
 * transcription", the owner's board 28).
 *
 * @property text what the recognizer heard, as it wrote it; may be empty where it heard no words.
 * @property isAutomatic whether it was made by "Transcribe voice messages automatically", not by the user's tap.
 * @property isFirst whether it was the first transcript made on this device, which says "On this phone".
 * @property language the speech language it was made in, as a BCP 47 tag; null for one from before it was kept.
 */
data class Transcript(
    val text: String,
    val isAutomatic: Boolean = false,
    val isFirst: Boolean = false,
    val language: String? = null,
)

/** What came of transcribing a message on the device. */
sealed interface TranscriptionResult {
    /** The recognizer wrote [text], in the speech [language] (a BCP 47 tag). */
    data class Recognized(
        val text: String,
        val language: String,
    ) : TranscriptionResult

    /** The device has no speech language ready for it: one has to be downloaded first ([LanguageDownload]). */
    data object LanguageUnavailable : TranscriptionResult

    /**
     * Android lets apps use its speech recognizer only while they hold the microphone permission, also for audio they
     * hand it themselves; it is not granted. Pingogram records nothing for it.
     */
    data object NeedsMicrophonePermission : TranscriptionResult

    /** The file could not be read, or the recognizer failed. */
    data object Failed : TranscriptionResult
}

/**
 * The speech languages of the device's own recognizer (IETF BCP 47 tags): [ready] to use, [pending] (Android means to
 * download them, which does not say that it is doing so), and [notDownloaded], which it supports once they are
 * downloaded (`VoiceTranscriber.download`). Android downloads and keeps all of them; Pingogram bundles none.
 */
data class TranscriptionLanguages(
    val ready: ImmutableList<String> = persistentListOf(),
    val pending: ImmutableList<String> = persistentListOf(),
    val notDownloaded: ImmutableList<String> = persistentListOf(),
)

/** How the download of a speech language goes, as far as Android tells. */
sealed interface LanguageDownload {
    /**
     * Android was asked, and has not said that it downloads the language: it may be asking the user first, or may have
     * dropped the request.
     */
    data object Requested : LanguageDownload

    /** Android means to download it at a time of its own, and tells no more of it, also not that it failed. */
    data object Scheduled : LanguageDownload

    /** Android is downloading it: [percent] of it is there. */
    data class Downloading(
        val percent: Int,
    ) : LanguageDownload

    /** It is on the device, ready to use. */
    data object Ready : LanguageDownload

    /** Android refused, could not download it, or did not answer. */
    data object Failed : LanguageDownload
}

/**
 * The settings of voice message transcription, kept on this device: whether others' voice and round video messages are
 * transcribed as they show ([automatic], off by default), and whether a transcript said "On this phone" yet
 * ([noticeShown]).
 */
data class TranscriptionSettings(
    val automatic: Boolean = false,
    val noticeShown: Boolean = false,
)
