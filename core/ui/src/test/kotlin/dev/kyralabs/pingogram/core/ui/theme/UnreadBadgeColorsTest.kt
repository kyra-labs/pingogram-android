package dev.kyralabs.pingogram.core.ui.theme

import dev.kyralabs.pingogram.core.domain.model.Contrast
import dev.kyralabs.pingogram.core.domain.model.ThemePalette
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UnreadBadgeColorsTest {
    @Test
    fun `an unread count is primary, muted or not on a selected row`() {
        val scheme = brandColorScheme(dark = false, Contrast.Standard)

        assertEquals(UnreadBadgeColors(scheme.primary, scheme.onPrimary), scheme.unreadBadgeColors(muted = false))
        assertEquals(
            UnreadBadgeColors(scheme.primary, scheme.onPrimary),
            scheme.unreadBadgeColors(muted = false, onSelectedRow = true),
        )
    }

    @Test
    fun `a muted count is surfaceContainerHighest at rest and the row's pair turned round on a selected row`() {
        val scheme = brandColorScheme(dark = true, Contrast.Standard)

        assertEquals(
            UnreadBadgeColors(scheme.surfaceContainerHighest, scheme.onSurfaceVariant),
            scheme.unreadBadgeColors(muted = true),
        )
        assertEquals(
            UnreadBadgeColors(scheme.onSecondaryContainer, scheme.secondaryContainer),
            scheme.unreadBadgeColors(muted = true, onSelectedRow = true),
        )
    }

    @Test
    fun `a muted badge stands out from a selected row and its digits from the badge, in every theme`() {
        ThemePalette.entries.forEach { palette ->
            listOf(false, true).forEach { dark ->
                Contrast.entries.forEach { contrast ->
                    val scheme = themeColorScheme(palette, dark, contrast)
                    val look = "$palette dark=$dark $contrast"
                    val selected = scheme.unreadBadgeColors(muted = true, onSelectedRow = true)
                    val resting = scheme.unreadBadgeColors(muted = true)

                    assertTrue(selected.container.contrastWith(scheme.secondaryContainer) >= NON_TEXT, look)
                    assertTrue(selected.content.contrastWith(selected.container) >= TEXT, look)
                    assertTrue(resting.content.contrastWith(resting.container) >= TEXT, look)
                }
            }
        }
    }

    private companion object {
        /** WCAG's minimum for a component against what is around it. */
        const val NON_TEXT = 3f

        /** WCAG's minimum for small text. */
        const val TEXT = 4.5f
    }
}
