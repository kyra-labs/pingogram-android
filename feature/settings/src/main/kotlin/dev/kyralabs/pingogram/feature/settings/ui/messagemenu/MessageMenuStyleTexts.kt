package dev.kyralabs.pingogram.feature.settings.ui.messagemenu

import androidx.annotation.StringRes
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.feature.settings.R

/** The style's name, also as the summary of the row that opens the page. */
@get:StringRes
internal val MessageMenuStyle.nameRes: Int
    get() =
        when (this) {
            MessageMenuStyle.NextToMessage -> R.string.settings_message_menu_next_to_message
            MessageMenuStyle.FromBottom -> R.string.settings_message_menu_from_bottom
        }

/** What the style does, for the page. */
@get:StringRes
internal val MessageMenuStyle.textRes: Int
    get() =
        when (this) {
            MessageMenuStyle.NextToMessage -> R.string.settings_message_menu_next_to_message_text
            MessageMenuStyle.FromBottom -> R.string.settings_message_menu_from_bottom_text
        }
