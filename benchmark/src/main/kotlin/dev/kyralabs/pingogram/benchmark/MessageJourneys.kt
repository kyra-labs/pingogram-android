package dev.kyralabs.pingogram.benchmark

import android.os.SystemClock
import android.view.accessibility.AccessibilityWindowInfo
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until

/*
 * Sending and deleting a message in the open conversation, for SendMessageBenchmark, and scrolling a long one under its
 * menu, for MessageMenuScrollBenchmark (`docs/PERFORMANCE.md` §9).
 */

/** Types [text] into the open conversation's composer, ready to send. */
internal fun MacrobenchmarkScope.typeMessage(text: String) {
    val field =
        device.wait(Until.findObject(By.res(COMPOSER_FIELD)), TIMEOUT_MS)
            ?: error("No composer after $TIMEOUT_MS ms.")
    field.text = text
    device.wait(Until.hasObject(By.res(SEND_BUTTON)), TIMEOUT_MS)
}

/** Taps send and waits for the bubble of [text] to show. */
internal fun MacrobenchmarkScope.sendTyped(text: String) {
    device.findObject(By.res(SEND_BUTTON))?.click() ?: error("No send button: type a message first.")
    if (!device.wait(Until.hasObject(By.descContains(text)), TIMEOUT_MS)) {
        error("The bubble of the message sent did not show within $TIMEOUT_MS ms.")
    }
}

/** Sends a text a few screens long and returns how it starts, which finds its bubble. */
internal fun MacrobenchmarkScope.sendLongText(): String {
    val start = "Pingogram benchmark ${System.nanoTime()}"
    typeMessage(start + LONG_TEXT_LINE.repeat(LONG_TEXT_LINES))
    sendTyped(start)
    return start
}

/** Opens the actions of the message whose bubble shows [text] with a long press, the keyboard down first. */
internal fun MacrobenchmarkScope.openMessageActions(text: String) {
    hideKeyboard()
    settledBubble(text).longClick()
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

/** The message's open actions, once their menu shows. */
private fun MacrobenchmarkScope.messageActions(): UiObject2 =
    device.wait(Until.findObject(By.res(MESSAGE_ACTIONS)), TIMEOUT_MS)
        ?: screenMissing("The message's actions did not open within $TIMEOUT_MS ms.")

/**
 * Deletes the message whose bubble shows [text] through its actions: a long press, "Delete", then the dialog's
 * "Delete". The journeys leave nothing behind in Saved Messages.
 *
 * The keyboard goes down first: the composer keeps the focus after a send, and with the keyboard up the window is too
 * short for the floating menu to show "Delete" (it moves the message into view and scrolls the rest). Where "Delete"
 * is still out of sight, the menu is scrolled to it. The bubble is found after that, once it has stopped moving
 * ([settledBubble]).
 */
internal fun MacrobenchmarkScope.deleteMessage(text: String) {
    hideKeyboard()
    settledBubble(text).longClick()
    deleteAction().click()
    device.wait(Until.findObject(By.res(DELETE_CONFIRM)), TIMEOUT_MS)?.click()
        ?: error("No confirmation to delete the message.")
    device.waitForIdle()
}

/**
 * The bubble of [text] in the open conversation's messages, once it has stopped moving ([settledObject]): after a send
 * the list scrolls the message into view. Only the message list is searched: the chat list's Saved Messages row shows
 * the same text as its last message.
 */
private fun MacrobenchmarkScope.settledBubble(text: String): UiObject2 =
    settledObject { messageList().wait(Until.findObject(By.descContains(text)), TIMEOUT_MS) }
        ?: error("The bubble of the message to delete is gone.")

/** "Delete" in the open message actions, scrolled into view where the menu has no room for it. */
private fun MacrobenchmarkScope.deleteAction(): UiObject2 {
    device.wait(Until.findObject(By.res(DELETE_ACTION)), SHORT_TIMEOUT_MS)?.let { return it }
    return messageActions().scrollUntil(Direction.DOWN, Until.findObject(By.res(DELETE_ACTION)))
        ?: error("No \"Delete\" in the message's actions.")
}

/**
 * Presses back once if the keyboard's window shows, which only hides it. Back with no keyboard would leave the
 * conversation, so the keyboard counts as shown only once two looks [SETTLE_STEP_MS] apart agree: one closing as the
 * message goes out may still have its window.
 */
private fun MacrobenchmarkScope.hideKeyboard() {
    if (keyboardShown()) {
        device.pressBack()
        device.waitForIdle()
    }
}

/** Whether the keyboard's window shows, once two looks [SETTLE_STEP_MS] apart agree. */
private fun MacrobenchmarkScope.keyboardShown(): Boolean {
    var shown = device.hasWindow(KEYBOARD)
    repeat(SETTLE_TRIES) {
        SystemClock.sleep(SETTLE_STEP_MS)
        val now = device.hasWindow(KEYBOARD)
        if (now == shown) return now
        shown = now
    }
    return shown
}

// The tags in feature:chat (ComposerField.kt, ComposerButtons.kt, MessageActionsMenu.kt,
// MessageActionsBottomSheet.kt, DeleteMessagesAlert.kt).
private const val COMPOSER_FIELD = "composer_field"
private const val SEND_BUTTON = "composer_send"
private const val DELETE_ACTION = "message_action_Delete"
private const val DELETE_CONFIRM = "delete_confirm"
private const val MESSAGE_ACTIONS = "message_actions"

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

/** How long to wait for what usually shows at once, before trying another way. */
private const val SHORT_TIMEOUT_MS = 2_000L

/** The keyboard's window, which UiAutomator lists while it shows. */
private val KEYBOARD = By.Window.type(AccessibilityWindowInfo.TYPE_INPUT_METHOD)
