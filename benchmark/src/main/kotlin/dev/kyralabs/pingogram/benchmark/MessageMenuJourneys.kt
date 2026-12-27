package dev.kyralabs.pingogram.benchmark

import android.graphics.Point
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until

/*
 * A message in the open conversation and its open actions, for MessageMenuScrollBenchmark, whose long text
 * MessageJourneys.kt deletes again, and MessageMenuOpenBenchmark, which only looks at a message that stays
 * (`docs/PERFORMANCE.md` §9).
 */

/** Types a text a few screens long for [sendTyped] and returns how it starts, which finds its bubble. */
internal fun MacrobenchmarkScope.typeLongText(): String {
    val start = "Pingogram benchmark ${System.nanoTime()}"
    typeMessage(start + LONG_TEXT_LINE.repeat(LONG_TEXT_LINES))
    return start
}

/** Opens the actions of the message whose bubble shows [text] with a tap, the keyboard down first. */
internal fun MacrobenchmarkScope.openMessageActions(text: String) {
    hideKeyboard()
    settledBubble(text).click()
    messageActions()
}

/**
 * Flings the long message under its open actions up to its start and back down, [MENU_FLINGS] times each way. Each
 * begins on the message right above the menu, wherever that leaves it room, and may end on what is around it.
 */
internal fun MacrobenchmarkScope.scrollUnderMessageActions() {
    val height = device.displayHeight
    val x = device.displayWidth / 2
    val from = messageActions().visibleBounds.top - height / MENU_GAP_FRACTION
    listOf(height / FLING_FRACTION, -height / FLING_FRACTION).forEach { distance ->
        repeat(MENU_FLINGS) {
            device.swipe(x, from, x, (from + distance).coerceAtLeast(0), FLING_STEPS)
            device.waitForIdle()
        }
    }
}

/**
 * Where to tap the message [KEPT_TEXT], which the user once sent to the open Saved Messages themselves: on its bubble,
 * near the end of its row, as their own messages are.
 */
internal fun MacrobenchmarkScope.keptMessage(): Point {
    val row =
        settledObject { messageList().wait(Until.findObject(By.descContains(KEPT_TEXT)), TIMEOUT_MS) }
            ?: screenMissing("Send \"$KEPT_TEXT\" to Saved Messages first, and keep it among the newest messages.")
    val bounds = row.visibleBounds
    return Point(bounds.right - (KEPT_TAP_INSET_DP * device.displayDensity()).toInt(), bounds.centerY())
}

/** Opens the actions of the message at [place] with a tap and lets them come to rest. */
internal fun MacrobenchmarkScope.openMessageActionsAt(place: Point) {
    device.click(place.x, place.y)
    messageActions()
    device.waitForIdle()
}

/** Closes the open actions with back, choosing none of them, and waits until they are gone. */
internal fun MacrobenchmarkScope.closeMessageActions() {
    device.pressBack()
    if (!device.wait(Until.gone(By.res(MESSAGE_ACTIONS)), TIMEOUT_MS)) {
        screenMissing("The message's actions did not close within $TIMEOUT_MS ms.")
    }
    device.waitForIdle()
}

/** The message's open actions, once their menu shows. */
internal fun MacrobenchmarkScope.messageActions(): UiObject2 =
    device.wait(Until.findObject(By.res(MESSAGE_ACTIONS)), TIMEOUT_MS)
        ?: screenMissing("The message's actions did not open within $TIMEOUT_MS ms.")

private const val MESSAGE_ACTIONS = "message_actions"

/** The text MessageMenuOpenBenchmark looks for in Saved Messages, and how far from its row's end it is tapped. */
private const val KEPT_TEXT = "Message menu benchmark"
private const val KEPT_TAP_INSET_DP = 48

/** Ninety short lines, within Telegram's 4,096 characters for a message: some three screens of a phone. */
private const val LONG_TEXT_LINE = "\nA line of a long text to scroll"
private const val LONG_TEXT_LINES = 90

/** The flings under a message's menu: how many each way, how far above it they begin, how far and how fast they go. */
private const val MENU_FLINGS = 3
private const val MENU_GAP_FRACTION = 20
private const val FLING_FRACTION = 3
private const val FLING_STEPS = 20

/** How long the journeys wait for a screen, as Journeys.kt. */
private const val TIMEOUT_MS = 10_000L
