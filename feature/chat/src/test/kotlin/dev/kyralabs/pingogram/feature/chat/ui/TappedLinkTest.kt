package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import dev.kyralabs.pingogram.core.ui.link.LocalAppUriHandler
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * A tapped link of a message's text ([rememberLinkOpener], [TappedLinkDialog]): a Telegram link opens at once, in
 * Pingogram, and so do an e-mail address and a phone number; any other asks first, "Open this link?" with its whole
 * address, where "Open link" and "Copy link" act on it and "Close" does nothing, each closing the question. Where the
 * screen shows no menus of a message's parts (the scheduled messages), every link opens at once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class TappedLinkTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val opened = mutableListOf<String>()
    private val events = mutableListOf<ChatEvent>()
    private val lift = MessageLiftState(showsPartMenus = true)

    private val handler =
        object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }

    /** The screen's link listener, with its question over it; links open through [handler]. */
    private fun setLinks(lift: MessageLiftState): LinkInteractionListener {
        lateinit var listener: LinkInteractionListener
        composeRule.setContent {
            CompositionLocalProvider(LocalAppUriHandler provides handler) {
                PingogramTheme(dynamicColor = false) {
                    listener = rememberLinkOpener(lift)
                    TappedLinkDialog(lift) { events += it }
                }
            }
        }
        composeRule.waitForIdle()
        return listener
    }

    private fun tap(
        listener: LinkInteractionListener,
        url: String,
    ) {
        composeRule.runOnIdle { listener.onClick(LinkAnnotation.Url(url)) }
        composeRule.waitForIdle()
    }

    @Test
    fun `a telegram link opens at once`() {
        val links = setLinks(lift)

        tap(links, TELEGRAM_URL)
        tap(links, TG_URL)

        assertEquals(listOf(TELEGRAM_URL, TG_URL), opened)
        assertNull(lift.tappedLink)
    }

    @Test
    fun `an e-mail address and a phone number open at once`() {
        val links = setLinks(lift)

        tap(links, MAIL_URL)
        tap(links, PHONE_URL)

        assertEquals(listOf(MAIL_URL, PHONE_URL), opened)
        assertNull(lift.tappedLink)
    }

    @Test
    fun `any other link asks first, with its whole address, and open link opens it`() {
        val links = setLinks(lift)

        tap(links, URL)
        composeRule.onNodeWithText(string(R.string.bot_link_title)).assertExists()
        composeRule.onNodeWithText(URL).assertExists()
        composeRule.onNodeWithText(string(R.string.message_action_open_link)).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf<String>(), opened)
        assertEquals(listOf<ChatEvent>(ReplyEvent.OpenUrl(URL)), events)
        assertNull(lift.tappedLink)
        composeRule.onNodeWithText(URL).assertDoesNotExist()
    }

    @Test
    fun `copy link copies it, and close does nothing, each closing the question`() {
        val links = setLinks(lift)

        tap(links, URL)
        composeRule.onNodeWithText(string(R.string.message_action_copy_link)).performClick()
        composeRule.waitForIdle()
        assertNull(lift.tappedLink)
        tap(links, URL)
        composeRule.onNodeWithText(string(R.string.link_dialog_close)).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf<ChatEvent>(ReplyEvent.CopyUrl(URL)), events)
        assertNull(lift.tappedLink)
        assertEquals(listOf<String>(), opened)
    }

    @Test
    fun `where the screen shows no menus of a message's parts, every link opens at once`() {
        val elsewhere = MessageLiftState()
        val links = setLinks(elsewhere)

        tap(links, URL)

        assertEquals(listOf(URL), opened)
        assertNull(elsewhere.tappedLink)
    }

    private fun string(
        @StringRes id: Int,
    ): String = RuntimeEnvironment.getApplication().getString(id)

    private companion object {
        const val URL = "https://example.org/page"
        const val TELEGRAM_URL = "https://t.me/material"
        const val TG_URL = "tg://resolve?domain=material"
        const val MAIL_URL = "mailto:ada@example.org"
        const val PHONE_URL = "tel:+15550100"
    }
}
