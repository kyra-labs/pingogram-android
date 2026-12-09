package dev.kyralabs.pingogram.benchmark

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.util.regex.Pattern

/*
 * Opening Saved Messages, the one chat the journeys open, from the chat list (Journeys.kt), wherever the list is
 * scrolled and wherever the row has moved to as other chats get messages.
 */

/**
 * Opens Saved Messages from the chat list and returns its messages. The journeys open no other chat: opening one marks
 * its messages as read. Off screen, the row is looked for from the list's top down ([savedMessagesFromTop]).
 */
internal fun MacrobenchmarkScope.openSavedMessages(): UiObject2 {
    waitForChatList()
    val row =
        tappableSavedMessages()
            ?: savedMessagesFromTop()
            ?: screenMissing("Saved Messages is not in the chat list. Send yourself a few messages there first.")
    tapUntilOpening(row)
    return device.wait(Until.findObject(By.res(MESSAGE_LIST)), TIMEOUT_MS)
        ?: screenMissing("Saved Messages did not open within $TIMEOUT_MS ms.")
}

/**
 * Taps [first] and, while no conversation starts to show within [OPEN_WAIT_MS], taps the row again where it is still
 * tappable, [OPEN_TAPS] times in all. A tap while the list still glides after a fling only stops the list, and the
 * row's bounds cannot tell: they are still while the list settles. A conversation shows its top bar in its first frame,
 * so no second tap lands on a conversation that is opening.
 */
private fun MacrobenchmarkScope.tapUntilOpening(first: UiObject2) {
    var row: UiObject2? = first
    var taps = 0
    while (row != null && taps < OPEN_TAPS) {
        row.click()
        taps++
        row = if (device.wait(Until.hasObject(By.res(CONVERSATION)), OPEN_WAIT_MS)) null else tappableSavedMessages()
    }
}

/**
 * Saved Messages' row once it has stopped moving ([settledObject]), if a tap on it reaches it, or null. The folder tabs
 * float over the list's top and the navigation bar over its bottom: a tap on a row partly under them lands on them
 * instead (and may open another screen). So its middle, where `click` taps, must lie below the tabs and above the bar
 * by 1/[CLEAR_MARGIN_FRACTION] of its height. [wait] is how long to wait for the row to show.
 */
private fun MacrobenchmarkScope.tappableSavedMessages(wait: Long = 0L): UiObject2? {
    val row = settledObject { device.wait(Until.findObject(By.res(SAVED_MESSAGES)), wait) } ?: return null
    val list = waitForChatList().visibleBounds
    val top = device.findObject(By.res(FOLDER_BAR))?.visibleBounds?.bottom ?: list.top
    val bottom = device.findObject(By.res(NAV_CHATS))?.visibleBounds?.top ?: list.bottom
    val bounds = row.visibleBounds
    val margin = bounds.height() / CLEAR_MARGIN_FRACTION
    return row.takeIf { bounds.centerY() in (top + margin)..(bottom - margin) }
}

/**
 * Saved Messages' row where a tap reaches it ([tappableSavedMessages]), looked for from the chat list's top down, up
 * to [SEARCH_SWIPES] swipes of half the list each, so a row half under the navigation bar after one is clear after
 * the next; or null. After [scrollChatList] the row may be above the screen, and as other chats get messages it moves
 * down. The swipes are counted, not stopped where UiAutomator thinks the list ends: its `scrollUntil` judges that
 * from scroll events, and on this list it stopped long before either end.
 */
private fun MacrobenchmarkScope.savedMessagesFromTop(): UiObject2? {
    scrollChatListToTop()
    return (0..SEARCH_SWIPES).firstNotNullOfOrNull { swipe ->
        if (swipe > 0) {
            val list = waitForChatList()
            setTabGestureMargins(list)
            list.scroll(Direction.DOWN, SEARCH_SWIPE_PERCENT)
            device.waitForIdle()
        }
        // The scroll to the top springs on after the tap; give the row a moment to come into view.
        val wait = if (swipe == 0) TOP_WAIT_MS else 0L
        tappableSavedMessages(wait)
    }
}

/**
 * Scrolls the chat list back to its top the way a person does: a tap on the Chats tab while it is selected
 * (`ScrollToTopOnReselect`). Without the floating navigation bar (a navigation rail), [TOP_SWIPES] swipes up.
 */
private fun MacrobenchmarkScope.scrollChatListToTop() {
    val tab = device.findObject(By.res(NAV_CHATS))
    if (tab != null) {
        tab.click()
    } else {
        repeat(TOP_SWIPES) {
            val list = waitForChatList()
            setTabGestureMargins(list)
            list.scroll(Direction.UP, 1f)
        }
    }
    device.waitForIdle()
}

// The tags in feature:chats (ChatListScreen.kt, FolderBar.kt) and feature:chat (ChatScreen.kt).
private const val SAVED_MESSAGES = "saved_messages"
private const val FOLDER_BAR = "folder_bar"
private const val MESSAGE_LIST = "message_list"

/** A conversation on screen: its messages, or its top bar's title (feature:chat's ChatTitle.kt), which come first. */
private val CONVERSATION: Pattern = Pattern.compile("message_list|chat_title")

/** How long the journey waits for Saved Messages to open. */
private const val TIMEOUT_MS = 10_000L

/** How long [tapUntilOpening] waits for a conversation to start showing after a tap, and how often it taps. */
private const val OPEN_WAIT_MS = 3_000L
private const val OPEN_TAPS = 3

/** How far [savedMessagesFromTop] looks down the chat list, and how much of it each swipe moves. */
private const val SEARCH_SWIPES = 30
private const val SEARCH_SWIPE_PERCENT = 0.5f

/** How far the middle of a row [tappableSavedMessages] taps keeps from the tabs and the bar: a quarter of the row. */
private const val CLEAR_MARGIN_FRACTION = 4

/** How many swipes up [scrollChatListToTop] makes where no navigation bar shows. */
private const val TOP_SWIPES = 10

/** How long [savedMessagesFromTop] waits for the row at the list's top, while the scroll there settles. */
private const val TOP_WAIT_MS = 2_000L
