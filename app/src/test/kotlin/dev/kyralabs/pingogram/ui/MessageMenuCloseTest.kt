package dev.kyralabs.pingogram.ui

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.MainActivityUiState
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.feature.chat.R as ChatR

/**
 * The lifted message menu (`docs/DESIGN_SYSTEM.md` §6 "Message actions") after an action that changes only the bubble,
 * on the real conversation: the menu leaves with its scrim, so the next tap reaches the conversation.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp-xxhdpi")
class MessageMenuCloseTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val activityRegistration = ActivityRegistration(HiltTestActivity::class.java)

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<HiltTestActivity>()

    private val tdlib =
        FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready).also { tdlib ->
            ChatsScript.install(tdlib)
            tdlib.on(TdApi.GetMessageProperties::class, TdResult.Success(TdApi.MessageProperties()))
            tdlib.on(TdApi.TranslateMessageText::class) {
                TdResult.Success(TdApi.FormattedText(TRANSLATION, emptyArray()))
            }
        }

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    @Test
    fun `after Translate the menu is gone, and a tap reaches the composer`() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PingogramApp(uiState = MainActivityUiState.SignedIn, navController = rememberNavController())
            }
        }
        val message = hasContentDescription(ChatsScript.olderMessage.getValue(ChatsScript.ADA), substring = true)
        val translate = hasTestTag("message_action_Translate")
        val scrim = hasContentDescription(string(ChatR.string.message_actions_close))

        tap(hasContentDescription(ChatsScript.ADA_TITLE, substring = true) and hasClickAction())
        await("the conversation") { exists(message) }
        composeRule.onNode(message).performTouchInput { longClick() }
        await("Translate in the menu") { exists(translate) }
        tap(translate)
        await("the translation") { exists(hasContentDescription(TRANSLATION, substring = true)) }

        assertFalse("the menu's scrim is still over the conversation", exists(scrim))
        tap(hasSetTextAction())
        composeRule.onNode(hasSetTextAction()).assertIsFocused()
    }

    private fun tap(matcher: SemanticsMatcher) {
        await("a node to tap: ${matcher.description}") { exists(matcher) }
        composeRule.onNode(matcher).performClick()
    }

    private fun exists(matcher: SemanticsMatcher) = composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    /** The screens' state comes from a background dispatcher. */
    private fun await(
        what: String,
        condition: () -> Boolean,
    ) = composeRule.waitUntil(what, TIMEOUT_MILLIS) {
        composeRule.waitForIdle()
        condition()
    }

    private fun string(id: Int): String = RuntimeEnvironment.getApplication().getString(id)

    private companion object {
        const val TRANSLATION = "La machine calcule les nombres de Bernoulli"
        const val TIMEOUT_MILLIS = 10_000L
    }
}
