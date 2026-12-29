package dev.kyralabs.pingogram.ui

import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.core.notifications.NotificationIntents
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.ui.ChatsScript.ADA_TITLE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Another chat's notification tapped while a chat is open, on one pane and on two, with and without a turn of the
 * phone before it: it replaces the open chat the same way each time, which takes its picked photos with it.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
class ChatPaneReplacedTest : ChatPaneHarness() {
    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    @Test
    fun `over the list`() = replacesTheOpenChat()

    @Test
    @Config(qualifiers = ON_ITS_SIDE)
    fun `over the list, the phone turned upright before`() = replacesTheOpenChat(turnedTo = UPRIGHT)

    @Test
    @Config(qualifiers = ON_ITS_SIDE)
    fun `beside the list`() = replacesTheOpenChat()

    @Test
    fun `beside the list, the phone turned on its side before`() = replacesTheOpenChat(turnedTo = ON_ITS_SIDE)

    private fun replacesTheOpenChat(turnedTo: String? = null) {
        start()
        open(ADA_TITLE)
        pickPhotos()
        turnedTo?.let(::turn)
        await(photo(1, of = 2))
        val before = ChatsScript.openAndClose(tdlib).size

        val notification =
            checkNotNull(NotificationIntents.openChat(RuntimeEnvironment.getApplication(), ChatsScript.GRACE))
        composeRule.runOnUiThread { activity.newIntent(notification) }

        await(messageOf(ChatsScript.GRACE))
        awaitNoCopies()
        assertFalse(shows(photo(1, of = 2)))
        assertFalse(shows(messageOf(ChatsScript.ADA)))
        assertEquals(REPLACED, ChatsScript.openAndClose(tdlib).drop(before))

        // One Back leaves it for the list: the replaced chat is not under it.
        back()
        await(rowOf(ADA_TITLE))
        awaitNone(messageOf(ChatsScript.GRACE))
        assertFalse(shows(messageOf(ChatsScript.ADA)))
        assertEquals(REPLACED + "-${ChatsScript.GRACE}", ChatsScript.openAndClose(tdlib).drop(before))
    }

    private companion object {
        val REPLACED = listOf("-${ChatsScript.ADA}", "+${ChatsScript.GRACE}")
    }
}
