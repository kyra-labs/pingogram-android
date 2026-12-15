package dev.kyralabs.pingogram.core.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** The container and content colors of an unread count's `Badge` ([unreadBadgeColors]). */
@Immutable
data class UnreadBadgeColors(
    val container: Color,
    val content: Color,
)

/**
 * An unread count's colors (`docs/DESIGN_SYSTEM.md` §2.2): `primary` / `onPrimary`; muted, a quiet tonal pair,
 * `surfaceContainerHighest` / `onSurfaceVariant`, which would vanish on a selected row's `secondaryContainer`, so there
 * ([onSelectedRow]) the row's own pair turned round, `onSecondaryContainer` / `secondaryContainer`: `secondary` would
 * fall under 3:1 against the row at medium and high contrast.
 */
fun ColorScheme.unreadBadgeColors(
    muted: Boolean,
    onSelectedRow: Boolean = false,
): UnreadBadgeColors =
    when {
        !muted -> UnreadBadgeColors(primary, onPrimary)
        onSelectedRow -> UnreadBadgeColors(onSecondaryContainer, secondaryContainer)
        else -> UnreadBadgeColors(surfaceContainerHighest, onSurfaceVariant)
    }
