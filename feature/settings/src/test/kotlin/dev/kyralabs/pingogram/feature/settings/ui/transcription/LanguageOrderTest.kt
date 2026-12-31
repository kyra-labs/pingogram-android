package dev.kyralabs.pingogram.feature.settings.ui.transcription

import dev.kyralabs.pingogram.core.domain.model.TranscriptionLanguages
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.Locale

/** The order of the page's languages: the user's own first, then by name. */
class LanguageOrderTest {
    private fun order(
        vararg tags: String,
        userLanguages: List<String> = emptyList(),
        ready: String = "en-IN",
        locale: Locale = Locale.ENGLISH,
    ): List<String> =
        TranscriptionLanguages(ready = persistentListOf(ready), notDownloaded = tags.toList().toImmutableList())
            .inPageOrder(userLanguages, locale)
            .notDownloaded

    @Test
    fun `languages are in the order of their names`() {
        assertEquals(listOf("cs-CZ", "de-DE", "hi-IN", "sv-SE"), order("sv-SE", "hi-IN", "de-DE", "cs-CZ"))
    }

    @Test
    fun `names are sorted as the app's language sorts them`() {
        // čeština, dánština, hindština: "č" comes after "c" in Czech, not after "z".
        assertEquals(
            listOf("cs-CZ", "da-DK", "hi-IN"),
            order("hi-IN", "da-DK", "cs-CZ", locale = Locale.forLanguageTag("cs")),
        )
    }

    @Test
    fun `the user's languages come first, in the user's order`() {
        assertEquals(
            listOf("ta-IN", "hi-IN", "cs-CZ", "de-DE"),
            order("cs-CZ", "de-DE", "hi-IN", "ta-IN", userLanguages = listOf("en-IN", "ta-IN", "hi-IN")),
        )
    }

    @Test
    fun `a language of the user's in another region comes first where theirs is not listed`() {
        assertEquals(
            listOf("de-DE", "de-CH", "cs-CZ"),
            order("cs-CZ", "de-DE", "de-CH", userLanguages = listOf("de-AT")),
        )
        assertEquals(
            listOf("cs-CZ", "en-US", "hi-IN"),
            order("hi-IN", "en-US", "cs-CZ", userLanguages = listOf("en-IN"), ready = "en-IN"),
        )
    }

    @Test
    fun `each part is sorted by itself`() {
        val languages =
            TranscriptionLanguages(
                ready = persistentListOf("hi-IN", "en-IN"),
                downloading = persistentListOf("sv-SE", "de-DE"),
                notDownloaded = persistentListOf("ja-JP", "cs-CZ"),
            )

        assertEquals(
            TranscriptionLanguages(
                ready = persistentListOf("en-IN", "hi-IN"),
                downloading = persistentListOf("de-DE", "sv-SE"),
                notDownloaded = persistentListOf("cs-CZ", "ja-JP"),
            ),
            languages.inPageOrder(emptyList(), Locale.ENGLISH),
        )
    }
}
