package dev.kyralabs.pingogram.core.ui.theme

import android.icu.util.ULocale
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import java.util.Locale

/**
 * The tracking for Pingogram's own strings in [locale]'s language (`docs/DESIGN_SYSTEM.md` §3.2): Google Sans Flex's
 * where its script is Latin, the one Google Sans Flex draws, and Material's for every other script ("ja", "ta", "ar",
 * "ru"…), which the system's fonts draw. A language without a known script keeps Google Sans Flex's.
 */
fun trackingOf(locale: Locale): Tracking {
    val script = ULocale.addLikelySubtags(ULocale.forLocale(locale)).script
    return if (script.isEmpty() || script == LATIN_SCRIPT) Tracking.GoogleSansFlex else Tracking.Material
}

/**
 * The tracking for [text] from people or from Telegram, by its first letter's script, as `TextDirection.Content` takes
 * its direction from its first strong character: Google Sans Flex's for Latin, Material's for any other script, and
 * null for text without letters (digits, emoji), which keeps the app language's. Allocates nothing.
 */
fun trackingOf(text: CharSequence): Tracking? {
    var index = 0
    while (index < text.length) {
        val codePoint = Character.codePointAt(text, index)
        if (Character.isLetter(codePoint)) {
            when (Character.UnicodeScript.of(codePoint)) {
                Character.UnicodeScript.LATIN -> return Tracking.GoogleSansFlex
                Character.UnicodeScript.COMMON, Character.UnicodeScript.INHERITED -> Unit
                else -> return Tracking.Material
            }
        }
        index += Character.charCount(codePoint)
    }
    return null
}

/**
 * [MaterialTheme.typography] for [text] from people or from Telegram ([trackingOf]): the same styles with the tracking
 * of its script, whatever the app's language. Both typographies are cached ([PingogramTheme]), so a list row picks one
 * without allocating; outside [PingogramTheme], and for text without letters, the theme's own.
 */
@Composable
@ReadOnlyComposable
fun MaterialTheme.typographyFor(text: CharSequence): Typography = typographyFor(trackingOf(text))

/** [MaterialTheme.typography] with [tracking], for text whose [trackingOf] was taken ahead; null keeps the theme's. */
@Composable
@ReadOnlyComposable
fun MaterialTheme.typographyFor(tracking: Tracking?): Typography {
    val typographies = LocalScriptTypographies.current ?: return typography
    return tracking?.let(typographies::of) ?: typography
}

/** The theme's typography with each [Tracking]: both cached by [pingogramTypography]. */
@Immutable
internal class ScriptTypographies(
    val googleSansFlex: Typography,
    val material: Typography,
) {
    fun of(tracking: Tracking): Typography = if (tracking == Tracking.Material) material else googleSansFlex
}

internal val LocalScriptTypographies = staticCompositionLocalOf<ScriptTypographies?> { null }

/** One style with each [Tracking], such as the message text ([ChatStyle.messageTextFor]). */
@Immutable
class ScriptTextStyles(
    val googleSansFlex: TextStyle,
    val material: TextStyle,
) {
    /** The style with [tracking]. */
    fun of(tracking: Tracking): TextStyle = if (tracking == Tracking.Material) material else googleSansFlex

    /** The style for [text] ([trackingOf]), or [fallback] for text without letters. */
    fun of(
        text: CharSequence,
        fallback: TextStyle,
    ): TextStyle = trackingOf(text)?.let(::of) ?: fallback

    override fun equals(other: Any?): Boolean =
        other is ScriptTextStyles && other.googleSansFlex == googleSansFlex && other.material == material

    override fun hashCode(): Int = googleSansFlex.hashCode() * HASH_MULTIPLIER + material.hashCode()

    private companion object {
        const val HASH_MULTIPLIER = 31
    }
}

// ISO 15924's code for Latin.
private const val LATIN_SCRIPT = "Latn"
