package dev.kyralabs.pingogram.benchmark

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until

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
        device.findObject(By.res(SAVED_MESSAGES))
            ?: savedMessagesFromTop()
            ?: screenMissing("Saved Messages is not in the chat list. Send yourself a few messages there first.")
    row.click()
    return device.wait(Until.findObject(By.res(MESSAGE_LIST)), TIMEOUT_MS)
        ?: error("Saved Messages did not open within $TIMEOUT_MS ms.")
}

/**
 * Saved Messages' row, settled ([settledObject]), looked for from the chat list's top down, up to [SEARCH_SWIPES]
 * swipes, or null. After [scrollChatList] the row may be above the screen, and as other chats get messages it moves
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
        settledObject { device.wait(Until.findObject(By.res(SAVED_MESSAGES)), wait) }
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

// The tags in feature:chats (ChatListScreen.kt) and feature:chat (ChatScreen.kt).
private const val SAVED_MESSAGES = "saved_messages"
private const val MESSAGE_LIST = "message_list"

/** How long the journey waits for Saved Messages to open. */
private const val TIMEOUT_MS = 10_000L

/** How far [savedMessagesFromTop] looks down the chat list, and how much of it each swipe moves. */
private const val SEARCH_SWIPES = 15
private const val SEARCH_SWIPE_PERCENT = 0.8f

/** How many swipes up [scrollChatListToTop] makes where no navigation bar shows. */
private const val TOP_SWIPES = 10

/** How long [savedMessagesFromTop] waits for the row at the list's top, while the scroll there settles. */
private const val TOP_WAIT_MS = 2_000L
