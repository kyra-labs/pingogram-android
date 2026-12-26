package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import dev.kyralabs.pingogram.core.ui.privacy.LocalPrivacyScreen

/**
 * The cover of a message's words shown outside its bubble (the pinned bar, the strip above the field, a sheet about a
 * message) while the privacy screen is on (`REQUIREMENTS.md` FR-X25), for text in [style], cut to [shape] if it has
 * one; null while it is off. There is no tap that shows them there: the message is shown in its bubble.
 */
@Composable
internal fun heldPrivacyCover(
    style: TextStyle,
    shape: Shape? = null,
): PrivacyCover? = currentPrivacyCover(style, shape, hidden = LocalPrivacyScreen.current)

/** Under [cover], and silent for screen readers, which must not hear what is held back; unchanged without one. */
internal fun Modifier.privacyHeld(cover: PrivacyCover?): Modifier =
    if (cover == null) this else clearAndSetSemantics {}.privacyCover(cover)
