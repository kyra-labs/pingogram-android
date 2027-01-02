package dev.kyralabs.pingogram.core.testing

import dev.kyralabs.pingogram.core.domain.model.LanguageDownload
import dev.kyralabs.pingogram.core.domain.model.TranscriptionLanguages
import dev.kyralabs.pingogram.core.domain.model.TranscriptionResult
import dev.kyralabs.pingogram.core.domain.repository.VoiceTranscriber
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow

/**
 * [VoiceTranscriber] answering [result] for every file ([transcribed] lists the paths asked for, [askedIn] the language
 * of each); [gate], when set, holds each answer until it completes, so a test sees the transcription under way.
 * Downloading a language tells what [downloads] gives for it ([requested] lists the languages asked for).
 */
class FakeVoiceTranscriber(
    override var isAvailable: Boolean = true,
    var result: TranscriptionResult = TranscriptionResult.Recognized("Hello from the voice message", "en-US"),
    var languages: TranscriptionLanguages? = TranscriptionLanguages(ready = persistentListOf("en-US")),
) : VoiceTranscriber {
    val transcribed = mutableListOf<String>()

    val askedIn = mutableListOf<String?>()

    var gate: CompletableDeferred<Unit>? = null

    /** How often [languages] was asked for. */
    var languagesAsked = 0
        private set

    val requested = mutableListOf<String>()

    var downloads: (language: String) -> Flow<LanguageDownload> = { emptyFlow() }

    override suspend fun transcribe(
        path: String,
        durationSeconds: Int,
        language: String?,
    ): TranscriptionResult {
        transcribed += path
        askedIn += language
        gate?.await()
        return result
    }

    override suspend fun languages(): TranscriptionLanguages? {
        languagesAsked++
        return languages
    }

    override fun download(language: String): Flow<LanguageDownload> =
        flow {
            requested += language
            emitAll(downloads(language))
        }
}
