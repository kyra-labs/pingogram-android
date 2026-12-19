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

    // Their strings are English, accented or mirrored.
    @Test
    fun `the pseudo-locales keep Google Sans Flex's tracking`() {
        listOf("en-XA", "ar-XB").forEach { tag ->
            assertEquals(tag, Tracking.GoogleSansFlex, trackingOf(Locale.forLanguageTag(tag)))
        }
    }

    @Test
    fun `text whose letters share a tracking takes it`() {
        mapOf(
            "Hello" to Tracking.GoogleSansFlex,
            "Tiếng Việt, 12:45 👍" to Tracking.GoogleSansFlex,
            "こんにちは" to Tracking.Material,
            "123 வணக்கம்" to Tracking.Material,
            "«مرحبا»" to Tracking.Material,
            "Ελλάδα" to Tracking.Material,
            "Привет" to Tracking.Material,
            "สวัสดี" to Tracking.Material,
            // Both take Material's.
            "東京 Москва" to Tracking.Material,
        ).forEach { (text, expected) -> assertEquals(text, expected, trackingOf(text)) }
    }

    @Test
    fun `text mixing Latin with other scripts keeps the app language's, so its Latin never changes`() {
        listOf("Ping 你好", "你好 Ping", "Ada: שלום!", "שרה is typing…").forEach { assertNull(it, trackingOf(it)) }
    }

    @Test
    fun `text without letters takes no tracking of its own`() {
        listOf("", "42", "👍 🙂", "12:45 · !?").forEach { assertNull(it, trackingOf(it)) }
    }
}
