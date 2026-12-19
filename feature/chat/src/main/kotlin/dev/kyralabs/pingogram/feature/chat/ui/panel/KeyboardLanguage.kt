package dev.kyralabs.pingogram.feature.chat.ui.panel

import java.util.Locale

/**
 * The language the on-screen keyboard types in now, so that ":" emoji suggestions match its words too, not only those
 * of the app's languages. Android reports no change of it, so [EmojiSuggestionState] reads it once per settled word.
 * Public only because `EmojiPanelViewModel`'s injected constructor takes it.
 */
interface KeyboardLanguage {
    /** The keyboard's IETF tag ("de-DE"), or null where the keyboard does not say. */
    suspend fun current(): String?
}

/**
 * [languages] with the [keyboard]'s language first and no other tag of that language, as keyword lists are kept per
 * language; [languages] as they are where the keyboard's is unknown (null).
 */
internal fun withKeyboardLanguage(
    keyboard: String?,
    languages: List<String>,
): List<String> {
    if (keyboard == null) return languages
    val language = keyboard.primaryLanguage()
    return listOf(keyboard) + languages.filterNot { it.primaryLanguage() == language }
}

/**
 * The tag a keyboard's subtype reports, where it says a language: a subtype of [mode] "keyboard" (not voice typing,
 * say) whose [tag] names a language; null for a missing, empty or undetermined ("und") one.
 */
internal fun keyboardLanguageTag(
    mode: String?,
    tag: String?,
): String? = tag?.takeIf { mode == KEYBOARD_MODE && it.primaryLanguage().isNotEmpty() }

private fun String.primaryLanguage(): String = Locale.forLanguageTag(this).language

/** The subtype mode of a keyboard, as `InputMethodSubtype.getMode()` gives it. */
private const val KEYBOARD_MODE = "keyboard"
