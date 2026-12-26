package dev.kyralabs.pingogram

import android.content.Intent
import android.os.Bundle
import android.os.Parcel
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performTouchInput
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.core.data.account.AccountRegistry
import dev.kyralabs.pingogram.core.data.account.AccountRegistryFile
import dev.kyralabs.pingogram.core.data.di.Accounts
import dev.kyralabs.pingogram.core.notifications.NotificationIntents
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.startup.LoginHint
import dev.kyralabs.pingogram.ui.ChatsScript
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import javax.inject.Inject
import dev.kyralabs.pingogram.feature.chat.R as ChatR

/**
 * The app opened again after Android destroyed its activity in the background and another account was shown meanwhile
 * (`docs/adr/0031-multiple-accounts.md`), end to end in [MainActivity]: nothing of the account shown before comes back,
 * and a chat a notification asks for opens.
 *
 * The first account's TDLib is a [FakeTdlibClient] with [ChatsScript]'s chats. The second's never answers, as TDLib's
 * library is not on the computer: its sign-in hint shows its tabs, with no chats.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MainActivityAccountSwitchedTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient =
        FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready)
            .also(ChatsScript::install)

    @Inject
    lateinit var accounts: Accounts

    @Inject
    lateinit var loginHint: LoginHint

    private val application get() = RuntimeEnvironment.getApplication()
    private lateinit var activity: ActivityController<MainActivity>

    @Before
    fun signInBothAccounts() {
        val files = application.noBackupFilesDir
        AccountRegistryFile { files.resolve(AccountRegistryFile.FILE_NAME) }
            .write(AccountRegistry(slots = listOf(FIRST, SECOND), active = FIRST))
        listOf("sign_in", "sign_in_$SECOND").forEach { files.resolve(it).writeText("1\nsigned_in\n") }
        hiltRule.inject()
        runBlocking { loginHint.read() }
    }

    @After
    fun closeTheApp() {
        activity.pause().stop().destroy()
    }

    @Test
    fun `the same account's chat is there again`() {
        open()
        openAda()

        val savedState = destroy()
        open(savedState)

        await(adasMessage)
    }

    @Test
    fun `another account starts at its chat list, not at the chat of the one before`() {
        open()
        openAda()

        val savedState = destroy()
        show(SECOND)
        open(savedState)

        await(chatsTab)
        assertFalse(shows(adasMessage))
        assertFalse(shows(back))
    }

    @Test
    fun `a notification of the account shown meanwhile opens its chat, above its chat list`() {
        accounts.switchTo(SECOND)
        open()
        await(chatsTab)

        val savedState = destroy()
        show(FIRST)
        open(savedState, notification = adasNotification())

        await(adasMessage)
        composeRule.runOnUiThread { activity.get().onBackPressedDispatcher.onBackPressed() }
        await(adasRow)
        await(chatsTab)
    }

    @Test
    fun `a notification of the account not shown switches to it and opens its chat`() {
        accounts.switchTo(SECOND)
        open()
        await(chatsTab)

        val savedState = destroy()
        open(savedState, notification = adasNotification())

        composeRule.waitUntil("the app opens again", TIMEOUT_MILLIS) { activity.get().isFinishing }
        val again = shadowOf(application).nextStartedActivity
        assertTrue(again.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK != 0)
        activity.pause().stop().destroy()
        activity = Robolectric.buildActivity(MainActivity::class.java, again).setup()
        await(adasMessage)
    }

    /** Opens the app, or again with what Android saved of it, and with [notification]'s intent if it was tapped. */
    private fun open(
        savedState: Bundle? = null,
        notification: Intent? = null,
    ) {
        activity = Robolectric.buildActivity(MainActivity::class.java)
        if (savedState == null) {
            activity.setup()
            return
        }
        activity
            .create(savedState)
            .start()
            .restoreInstanceState(savedState)
            .postCreate(savedState)
        notification?.let(activity::newIntent)
        activity.resume().visible()
    }

    /**
     * Android destroys the activity in the background, not finishing it. Returns what it saved, copied before as
     * Android does: the screens empty the state they share with it as they go.
     */
    private fun destroy(): Bundle {
        val live = Bundle()
        activity.pause().stop().saveInstanceState(live)
        val savedState = live.parcelled()
        assertFalse(activity.get().isFinishing)
        activity.destroy()
        composeRule.waitForIdle()
        return savedState
    }

    private fun Bundle.parcelled(): Bundle {
        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(this)
            parcel.setDataPosition(0)
            return checkNotNull(parcel.readBundle(javaClass.classLoader))
        } finally {
            parcel.recycle()
        }
    }

    /** Shows [slot]'s account, whose sign-in hint the next start then reads. */
    private fun show(slot: Int) {
        accounts.switchTo(slot)
        runBlocking { loginHint.read() }
    }

    private fun openAda() {
        await(adasRow)
        composeRule.onNode(adasRow).performTouchInput { click(Offset(centerX, centerY)) }
        await(adasMessage)
    }

    private fun adasNotification(): Intent =
        checkNotNull(NotificationIntents.openChat(application, chatId = ChatsScript.ADA, slot = FIRST))

    private fun await(matcher: SemanticsMatcher) =
        composeRule.waitUntil("${matcher.description} shows", TIMEOUT_MILLIS) { shows(matcher) }

    private fun shows(matcher: SemanticsMatcher) = composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    private val adasRow = hasContentDescription(ChatsScript.ADA_TITLE, substring = true) and hasClickAction()

    /** A message only the open conversation shows, never the chat's row. */
    private val adasMessage =
        hasContentDescription(ChatsScript.olderMessage.getValue(ChatsScript.ADA), substring = true)

    private val chatsTab
        get() =
            application.getString(R.string.nav_chats).let { name ->
                (hasText(name) or hasContentDescription(name)) and isSelectable()
            }

    private val back get() = hasContentDescription(application.getString(ChatR.string.chat_back))

    private companion object {
        const val FIRST = 0
        const val SECOND = 1
        const val TIMEOUT_MILLIS = 10_000L
    }
}
