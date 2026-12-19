package dev.kyralabs.pingogram.core.ui.theme

import android.icu.util.ULocale
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale

/**
 * The tracking for Pingogram's own strings in [locale]'s language (`docs/DESIGN_SYSTEM.md` §3.2): Google Sans Flex's
 * where its script is Latin, the one Google Sans Flex draws, and Material's for every other script ("ja", "ta", "ar",
 * "ru"…), which the system's fonts draw. A language without a known script, and Android's pseudo-locales, whose
 * strings are Latin, keep Google Sans Flex's.
 */
fun trackingOf(locale: Locale): Tracking {
    if (locale.country in PSEUDO_LOCALE_REGIONS) return Tracking.GoogleSansFlex
    val script = ULocale.addLikelySubtags(ULocale.forLocale(locale)).script
    return if (script.isEmpty() || script == LATIN_SCRIPT) Tracking.GoogleSansFlex else Tracking.Material
}

/**
 * The tracking of [text] from people or from Telegram, when all its letters take the same one: Google Sans Flex's for
 * Latin, Material's for the other scripts. Null for text without letters (digits, emoji) and for text that mixes Latin
 * with other scripts, which keep the app language's, so Latin never changes. Allocates nothing, but reads the whole
 * text: lists remember it per text.
 */
fun trackingOf(text: CharSequence): Tracking? {
    var found: Tracking? = null
    var index = 0
    while (index < text.length) {
        val codePoint = Character.codePointAt(text, index)
        val tracking = letterTracking(codePoint)
        if (tracking != null && found != null && tracking != found) return null
        if (tracking != null) found = tracking
        index += Character.charCount(codePoint)
    }
    return found
}

/**
 * [MaterialTheme.typography] with [tracking] ([trackingOf] of text from people or from Telegram), whatever the app's
 * language. Both typographies are cached ([PingogramTheme]), so a list row picks one without allocating; null, and
 * outside [PingogramTheme], the theme's own.
 */
@Composable
@ReadOnlyComposable
fun MaterialTheme.typographyFor(tracking: Tracking?): Typography {
    val typographies = LocalScriptTypographies.current ?: return typography
    return tracking?.let(typographies::of) ?: typography
}

/** The tracking of the app language ([trackingOf]), taken again only when the language changes. */
@Composable
internal fun rememberAppTracking(): Tracking {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale) { trackingOf(locale) }
}

private fun letterTracking(codePoint: Int): Tracking? =
    if (!Character.isLetter(codePoint)) {
        null
    } else {
        when (Character.UnicodeScript.of(codePoint)) {
            Character.UnicodeScript.LATIN -> Tracking.GoogleSansFlex
            Character.UnicodeScript.COMMON, Character.UnicodeScript.INHERITED -> null
            else -> Tracking.Material
        }
    }

// ISO 15924's code for Latin.
private const val LATIN_SCRIPT = "Latn"

// Android's pseudo-locales en-XA and ar-XB: accented and mirrored English.
private val PSEUDO_LOCALE_REGIONS = setOf("XA", "XB")
