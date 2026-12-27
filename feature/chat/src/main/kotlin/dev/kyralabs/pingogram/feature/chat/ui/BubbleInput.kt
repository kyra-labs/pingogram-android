package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Immutable

/**
 * A bubble's input in a list: its row's focus, which it shows ([focus]), and the message's actions, which its taps open
 * ([opener]). The copy the menu lifts has none.
 */
@Immutable
internal class BubbleInput(
    val focus: MutableInteractionSource,
    val opener: ActionsOpener,
)
