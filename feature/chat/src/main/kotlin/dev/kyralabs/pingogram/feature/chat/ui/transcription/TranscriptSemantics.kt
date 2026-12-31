package dev.kyralabs.pingogram.feature.chat.ui.transcription

import android.content.res.Resources
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.TranscriptionEffect
import dev.kyralabs.pingogram.feature.chat.ui.TranscriptionEvent
import dev.kyralabs.pingogram.feature.chat.ui.ai.languageName

/** The text screen readers hear of [transcript], in the bubble's description. */
internal fun transcriptDescription(
    resources: Resources,
    transcript: BubbleTranscript,
): String =
    when (transcript) {
        BubbleTranscript.Transcribing -> {
            resources.getString(R.string.transcription_transcribing)
        }

        is BubbleTranscript.Shown -> {
            shownDescription(resources, transcript)
        }

        BubbleTranscript.LanguageUnavailable -> {
            resources.getString(R.string.transcription_no_language_ready)
        }

        BubbleTranscript.Failed -> {
            resources.getString(R.string.transcription_failed)
        }
    }

/** The text, with the language it was made in where another can be chosen, and how making it in another one goes. */
private fun shownDescription(
    resources: Resources,
    transcript: BubbleTranscript.Shown,
): String {
    val locale = resources.configuration.locales[0]
    val text = transcript.text.ifEmpty { resources.getString(R.string.transcription_no_words) }
    val made = transcript.languages?.made
    val retry =
        transcript.languages?.run {
            working?.let { resources.getString(R.string.transcription_a11y_transcribing_in, languageName(it, locale)) }
                ?: failed?.let { resources.getString(R.string.transcription_failed_in, languageName(it, locale)) }
        }
    val spoken =
        if (made == null) {
            resources.getString(R.string.transcription_a11y_text, text)
        } else {
            resources.getString(R.string.transcription_a11y_text_in, languageName(made, locale), text)
        }
    return listOfNotNull(retry, spoken).joinToString(separator = "\n")
}

/**
 * What the language of [bubble]'s transcript offers screen readers, any number of them: "Transcribe in Hindi (India)"
 * for each language ready but the one it is in or is being made in.
 */
internal fun languageActions(
    resources: Resources,
    bubble: ChatItem.Bubble,
): List<Pair<String, ChatEvent>> {
    val languages = (bubble.transcript as? BubbleTranscript.Shown)?.languages ?: return emptyList()
    val locale = resources.configuration.locales[0]
    return languages.ready.filter { it != (languages.working ?: languages.made) }.map { language ->
        resources.getString(R.string.transcription_transcribe_in, languageName(language, locale)) to
            TranscriptionEvent.ChooseLanguage(bubble.id, language)
    }
}

/**
 * The custom actions of a voice or round video [bubble] for screen readers, where the device can transcribe
 * ([canTranscribe]): "Transcribe voice message" or "Hide text", and "Download a language" or "Try again" where the
 * transcript failed; as label and event pairs.
 */
internal fun transcriptActions(
    resources: Resources,
    bubble: ChatItem.Bubble,
    canTranscribe: Boolean,
): List<Pair<String, ChatEvent>> {
    val isVideo = bubble.content is MessageContent.VideoNote
    if (!canTranscribe || !(isVideo || bubble.content is MessageContent.VoiceNote)) return emptyList()
    val transcript = bubble.transcript
    val toggle =
        if (transcript.isOpen || transcript == BubbleTranscript.Transcribing) {
            resources.getString(R.string.transcription_hide) to TranscriptionEvent.Hide(bubble.id)
        } else {
            val label = if (isVideo) R.string.transcription_transcribe_video else R.string.transcription_transcribe
            resources.getString(label) to TranscriptionEvent.Transcribe(bubble.id)
        }
    val more =
        when (transcript) {
            BubbleTranscript.LanguageUnavailable -> {
                resources.getString(R.string.transcription_download_language) to
                    TranscriptionEvent.OpenLanguages(bubble.id)
            }

            BubbleTranscript.Failed -> {
                resources.getString(R.string.transcription_try_again) to TranscriptionEvent.Transcribe(bubble.id)
            }

            else -> {
                null
            }
        }
    return listOfNotNull(toggle, more)
}

/**
 * The snackbar of [effect]: why the microphone permission is asked for, or that it was refused. The page of speech
 * languages opens without one ([openLanguages]).
 */
internal fun transcriptionNotice(
    effect: TranscriptionEffect,
    resources: Resources,
    openLanguages: () -> Unit,
): String =
    when (effect) {
        TranscriptionEffect.ExplainMicrophone -> {
            resources.getString(R.string.transcription_permission_rationale)
        }

        TranscriptionEffect.MicrophoneDenied -> {
            resources.getString(R.string.transcription_permission_denied)
        }

        TranscriptionEffect.OpenLanguages -> {
            openLanguages()
            ""
        }
    }
