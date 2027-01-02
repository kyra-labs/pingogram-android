package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.domain.model.LanguageDownload
import dev.kyralabs.pingogram.core.domain.model.TranscriptionLanguages
import dev.kyralabs.pingogram.core.domain.model.TranscriptionResult
import kotlinx.coroutines.flow.Flow

/**
 * Turns a voice or round video message's audio into text on the device (`docs/DESIGN_SYSTEM.md` §6 "Voice message
 * transcription"): Android's own on-device speech recognizer, Android 13 and later. Pingogram bundles no model and
 * sends nothing anywhere; Android downloads and keeps the speech languages, also those Pingogram asks for ([download]).
 */
interface VoiceTranscriber {
    /** Whether this device can transcribe: Android 13 or later with an on-device recognizer. */
    val isAvailable: Boolean

    /**
     * The text of the audio file at [path] (Ogg Opus voice messages, MP4 round videos), about [durationSeconds] long.
     * In [language] (a BCP 47 tag) where it is ready, else in one that fits Pingogram's and the system's languages,
     * else in the first one ready. Runs off the main thread and may take about as long as the audio; never throws.
     * Cancelling stops it.
     */
    suspend fun transcribe(
        path: String,
        durationSeconds: Int,
        language: String? = null,
    ): TranscriptionResult

    /** The recognizer's languages; null where it cannot tell (or [isAvailable] is false). */
    suspend fun languages(): TranscriptionLanguages?

    /**
     * Asks Android to download the speech [language], one of [TranscriptionLanguages.notDownloaded] or
     * [TranscriptionLanguages.pending], and tells how it goes. Android may ask the user first. The flow ends with
     * [LanguageDownload.Ready] or [LanguageDownload.Failed], or with [LanguageDownload.Scheduled] or
     * [LanguageDownload.Requested] where Android tells no more; [languages] then knows. Each collection asks again;
     * cancelling it ends the news, not the download, which is Android's.
     */
    fun download(language: String): Flow<LanguageDownload>
}
