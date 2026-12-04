package dev.kyralabs.pingogram.feature.chat.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable

/**
 * An action of the conversation's top bar, such as a forum's "New topic" or a topic's "Manage topic": a button in the
 * detailed header, an item of "More options" in the compact one. Where it has a [menu], a tap opens it, anchored to
 * what was tapped, in place of [onClick].
 */
@Immutable
internal class BarAction(
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
    val onClick: () -> Unit = {},
    val menu: (@Composable (expanded: Boolean, onDismiss: () -> Unit) -> Unit)? = null,
)
