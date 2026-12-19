package dev.kyralabs.pingogram.core.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

/**
 * Which tracking text takes (`docs/DESIGN_SYSTEM.md` §3.2): Google Sans Flex's for Latin, the script it draws, and
 * Material's for the scripts the system's fonts draw. Robolectric for Android's ICU, which knows each language's
 * script.
 */
@RunWith(RobolectricTestRunner::class)
class ScriptTrackingTest {
    @Test
    fun `languages written in Latin keep Google Sans Flex's tracking`() {
        listOf("en", "en-GB", "vi", "pt-BR", "de", "tr", "id", "sr-Latn").forEach { tag ->
            assertEquals(tag, Tracking.GoogleSansFlex, trackingOf(Locale.forLanguageTag(tag)))
        }
    }

    @Test
    fun `languages in other scripts take Material's tracking`() {
        val tags = listOf("ja", "zh-CN", "zh-TW", "ko", "ta", "hi", "ar", "fa", "he", "th", "ru", "uk", "el", "sr")

        tags.forEach { tag -> assertEquals(tag, Tracking.Material, trackingOf(Locale.forLanguageTag(tag))) }
    }

    @Test
    fun `a language without a known script keeps Google Sans Flex's tracking`() {
        assertEquals(Tracking.GoogleSansFlex, trackingOf(Locale.ROOT))
    }

    @Test
    fun `text takes the tracking of its first letter's script`() {
        mapOf(
            "Hello" to Tracking.GoogleSansFlex,
            "Tiếng Việt" to Tracking.GoogleSansFlex,
            "12:45 Ping 你好" to Tracking.GoogleSansFlex,
            "こんにちは" to Tracking.Material,
            "你好 Ping" to Tracking.Material,
            "123 வணக்கம்" to Tracking.Material,
            "«مرحبا»" to Tracking.Material,
            "Ελλάδα" to Tracking.Material,
            "Привет" to Tracking.Material,
            "สวัสดี" to Tracking.Material,
        ).forEach { (text, expected) -> assertEquals(text, expected, trackingOf(text)) }
    }

    @Test
    fun `text without letters takes no tracking of its own`() {
        listOf("", "42", "👍 🙂", "12:45 · !?").forEach { assertNull(it, trackingOf(it)) }
    }
}
