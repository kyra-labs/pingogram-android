package dev.kyralabs.pingogram.feature.settings.ui.transcription

import dev.kyralabs.pingogram.core.domain.model.TranscriptionLanguages
import kotlinx.collections.immutable.toImmutableList
import java.text.Collator
import java.util.Locale

/**
 * The languages as the page lists them: in each part, those Pingogram and the phone are set to first ([userLanguages],
 * BCP 47 tags in the user's order), then the others by their name in [locale]. Where the recognizer lacks a language of
 * the user's in that region, it is found in its others.
 */
internal fun TranscriptionLanguages.inPageOrder(
    userLanguages: List<String>,
    locale: Locale,
): TranscriptionLanguages {
    val listed = ready + downloading + notDownloaded
    val wanted =
        userLanguages.flatMap { tag ->
            listed.filter { it.equals(tag, ignoreCase = true) }.ifEmpty {
                listed.filter { it.languageAlone() == tag.languageAlone() }
            }
        }
    val names = listed.associateWith { Locale.forLanguageTag(it).getDisplayName(locale) }
    val order =
        compareBy<String> { tag -> wanted.indexOf(tag).takeIf { it >= 0 } ?: wanted.size }
            .thenBy(Collator.getInstance(locale)) { names.getValue(it) }
    return TranscriptionLanguages(
        ready = ready.sortedWith(order).toImmutableList(),
        downloading = downloading.sortedWith(order).toImmutableList(),
        notDownloaded = notDownloaded.sortedWith(order).toImmutableList(),
    )
}

private fun String.languageAlone(): String = Locale.forLanguageTag(this).language
