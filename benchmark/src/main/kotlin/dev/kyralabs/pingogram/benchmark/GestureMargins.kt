package dev.kyralabs.pingogram.benchmark

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiObject2

/*
 * Where the journeys' gestures on a list start and end: inside it, clear of the system's back gesture along the sides
 * and of what floats over its bottom, which would take a gesture that starts on it.
 */

/**
 * Margins for a gesture on the open conversation's [list] that keep it where the messages show. The list starts below
 * the top bar (the sheet it scrolls in does, `ContentSheet`), but reaches the window's bottom: the composer floats over
 * its end, and a gesture starting on it would focus or scroll the field instead of the messages. So the bottom margin
 * clears the composer's field by the side margin, clear of the system's back gesture (or a [COVERED_FRACTION] of the
 * list where it shows none), the sides and the top keep that margin, and at least a [MIN_GESTURE_FRACTION] of the list
 * is left for the gesture.
 */
internal fun MacrobenchmarkScope.setMessageGestureMargins(list: UiObject2) {
    val bounds = list.visibleBounds
    val composerTop = device.findObject(By.res(COMPOSER_FIELD))?.visibleBounds?.top
    val covered = composerTop?.let { bounds.bottom - it } ?: (bounds.height() / COVERED_FRACTION)
    setGestureMarginsAbove(list, covered)
}

/**
 * Margins for a gesture on a [list] on a tab (the chat list, the Settings page) that keep it where its content shows.
 * Such a list reaches the window's bottom behind the floating navigation bar, which a gesture starting there reaches
 * instead of the list: with the side margin alone, every fling down began on the bar and left the list where it was.
 * So the bottom margin clears the bar's top (its tabs are as tall as the pill, [NAV_CHATS]) by the side margin; where
 * no bar shows (a navigation rail, or a screen pushed above the tab, which does not place it), the side margin alone.
 */
internal fun MacrobenchmarkScope.setTabGestureMargins(list: UiObject2) {
    val bounds = list.visibleBounds
    val barTop =
        device
            .findObject(By.res(NAV_CHATS))
            ?.visibleBounds
            ?.top
            ?.takeIf { it in bounds.top..bounds.bottom }
    setGestureMarginsAbove(list, covered = barTop?.let { bounds.bottom - it } ?: 0)
}

/**
 * Margins for a gesture on [list] that stay clear of what [covered] pixels of its bottom hide, by the side margin
 * (clear of the system's back gesture), with that margin on the other sides, and at least a [MIN_GESTURE_FRACTION]
 * of the list left for the gesture.
 */
private fun MacrobenchmarkScope.setGestureMarginsAbove(
    list: UiObject2,
    covered: Int,
) {
    val side = device.displayWidth / GESTURE_MARGIN_FRACTION
    val height = list.visibleBounds.height()
    val bottom = (covered + side).coerceAtMost(height - side - height / MIN_GESTURE_FRACTION)
    list.setGestureMargins(side, side, side, bottom.coerceAtLeast(side))
}

// The tags in feature:chat (ComposerField.kt) and :app (PingogramNavigationBar.kt: the Chats tab of the floating
// navigation bar, as tall as its pill).
private const val COMPOSER_FIELD = "composer_field"
internal const val NAV_CHATS = "nav_chats"

/** A fifth of the window's width, as the journeys' other gestures keep along each side ([fling]). */
private const val GESTURE_MARGIN_FRACTION = 5

/** How much of a conversation's list the composer is taken to cover where its field does not show: a quarter. */
private const val COVERED_FRACTION = 4

/** How much of a list a gesture keeps at least, whatever its margins: a third. */
private const val MIN_GESTURE_FRACTION = 3
