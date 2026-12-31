package dev.kyralabs.pingogram.feature.chat.ui.transcription

import dev.kyralabs.pingogram.core.domain.model.Transcript
import dev.kyralabs.pingogram.core.domain.repository.TranscriptRepository
import dev.kyralabs.pingogram.core.domain.repository.VoiceTranscriber
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

/**
 * The speech languages of chat [chatId]'s transcripts: those ready on the device when last asked ([ask]), the one
 * chosen for the chat ([chosen]), and the texts being made again in another ([retry]).
 */
internal class ChatSpeechLanguages(
    private val chatId: Long,
    private val transcriber: VoiceTranscriber,
    private val transcripts: TranscriptRepository,
) {
    private val ready = MutableStateFlow<ImmutableList<String>>(persistentListOf())

    private val retries = MutableStateFlow<PersistentMap<Long, Retry>>(persistentMapOf())

    val state: Flow<State> = combine(ready, retries, ::State)

    /** Asks the recognizer which languages are ready; whether one is. Never beside another recognizer's work. */
    suspend fun ask(): Boolean {
        val languages = transcriber.languages() ?: return false
        ready.value = languages.ready
        return languages.ready.isNotEmpty()
    }

    /** The language chosen for the chat; null for the one that fits the user's languages. */
    suspend fun chosen(): String? = transcripts.language(chatId).first()

    suspend fun choose(language: String) {
        transcripts.setLanguage(chatId, language)
    }

    /** Message [messageId]'s text is being made again in [language], or could not be ([failed]). */
    fun retry(
        messageId: Long,
        language: String,
        failed: Boolean = false,
    ) = retries.update { it.putting(messageId, Retry(language, failed)) }

    /** Message [messageId]'s text is not being made again, or no longer. */
    fun settle(messageId: Long) = retries.update { it.removing(messageId) }

    data class Retry(
        val language: String,
        val failed: Boolean,
    )

    data class State(
        val ready: ImmutableList<String>,
        val retries: Map<Long, Retry>,
    ) {
        /** What message [messageId]'s bubble offers beside its [transcript]: nothing while there is no choice. */
        fun of(
            messageId: Long,
            transcript: Transcript,
        ): TranscriptLanguages? {
            if (ready.size < 2) return null
            val retry = retries[messageId]
            return TranscriptLanguages(
                made = transcript.language,
                ready = ready,
                working = retry?.takeUnless { it.failed }?.language,
                failed = retry?.takeIf { it.failed }?.language,
            )
        }
    }
}
