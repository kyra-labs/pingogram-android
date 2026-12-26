package dev.kyralabs.pingogram.ui

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.ui.ChatsScript.ADA_TITLE
import dev.kyralabs.pingogram.ui.ChatsScript.GRACE_TITLE
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * A chat opened from the chat list, over it or beside it, whose activity Android destroys in the background as it does
 * for memory: what the attach menu held is there again, and its copy goes once the user leaves the chat.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
class ChatPaneDestroyedByAndroidTest : ChatPaneHarness() {
    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    @Test
    fun `over the list, a picked photo is there again, and its copy goes once the user leaves the chat`() {
        start()
        keepsPhoto()
    }

    @Test
    @Config(qualifiers = "w840dp-h891dp-xxhdpi")
    fun `beside the list, after another chat, it is there again, and its copy goes once the user leaves the chat`() {
        start()
        open(GRACE_TITLE)
        await(messageOf(ChatsScript.GRACE))
        keepsPhoto()
    }

    @Test
    fun `in the tab of a forum's topic it is there again, once the tabs have loaded`() {
        ForumScript(tdlib, showsTabs = true)
        start()
        keepsPhoto(chat = ForumScript.TITLE, tab = ForumScript.TOPIC_NAME)
    }

    @Test
    fun `turned on its side meanwhile, the phone shows it beside the list`() {
        start()
        keepsPhoto(comesBackIn = ON_ITS_SIDE)
    }

    /**
     * Picks a photo in [chat], in its [tab] if not null, and finds it again after Android destroyed the activity, in
     * a window of the qualifiers [comesBackIn] if not null.
     */
    private fun keepsPhoto(
        chat: String = ADA_TITLE,
        tab: String? = null,
        comesBackIn: String? = null,
    ) {
        open(chat)
        if (tab != null) click(hasText(tab) and hasClickAction())
        pickPhotos(count = 1)
        val copies = copies()
        assertEquals("Copies: $copies", 1, copies.size)

        destroyAndComeBack(comesBackIn)

        await(photo(1, of = 1))
        assertEquals(copies, copies())

        leaveTheChat()
        awaitNoCopies()
    }
}
