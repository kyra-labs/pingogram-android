package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.ui.semantics.CustomAccessibilityAction

/**
 * The most custom actions a node may have. Compose has ids for 32 and throws from the 32nd on ("Can't have more than
 * 32 custom actions for one widget"), as soon as an accessibility service reads the node.
 */
const val MAX_CUSTOM_ACTIONS = 31

/**
 * The custom actions of a node whose [own] ones, between [before] and [after], can be any number: all of them where
 * they fit in [MAX_CUSTOM_ACTIONS]; else as many of [own] as do, then [showAll], which offers every one of them another
 * way (a list). [before] and [after], the actions every such node has, always stay: they must leave room for [showAll].
 */
fun customActionsWithinLimit(
    before: List<CustomAccessibilityAction>,
    own: List<CustomAccessibilityAction>,
    after: List<CustomAccessibilityAction>,
    showAll: CustomAccessibilityAction,
): List<CustomAccessibilityAction> {
    val room = MAX_CUSTOM_ACTIONS - before.size - after.size
    val shown = if (own.size <= room) own else own.take((room - 1).coerceAtLeast(0)) + showAll
    return (before + shown + after).take(MAX_CUSTOM_ACTIONS)
}
