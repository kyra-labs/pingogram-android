package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Immutable

/**
 * What a bubble shows of its input, and what its taps open: in a list its row's focus ([focus]) and the message's
 * actions ([opener]); in the copy the menu lifts only the press that opened it ([press]), as nothing there acts.
 */
@Immutable
internal class BubbleInput(
    val press: BubblePress?,
    val focus: MutableInteractionSource? = null,
    val opener: ActionsOpener? = null,
)
