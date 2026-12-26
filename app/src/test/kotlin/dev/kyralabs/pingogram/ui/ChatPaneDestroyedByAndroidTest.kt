package dev.kyralabs.pingogram.ui

import android.os.Bundle
import android.os.Parcel
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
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
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.FakeActivityResultRegistry
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.ui.ChatsScript.ADA_TITLE
import dev.kyralabs.pingogram.ui.ChatsScript.GRACE_TITLE
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import dev.kyralabs.pingogram.feature.chat.R as ChatR

/**
 * A chat opened from the chat list, over it or beside it, whose activity Android destroys in the background as it does
 * for memory: what the attach menu held is there again, and its copy goes once the user leaves the chat.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatPaneDestroyedByAndroidTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val activityRegistration = ActivityRegistration(HiltTestActivity::class.java)

    /** Runs the frames of the activities the test starts itself. */
    @get:Rule(order = 2)
    val composeRule = createEmptyComposeRule()

    private val tdlib =
        FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready)
            .also(ChatsScript::install)

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    private val gallery = FakeActivityResultRegistry()
    private lateinit var activity: ActivityController<HiltTestActivity>

    @After
    fun closeTheApp() {
        activity.pause().stop().destroy()
    }

    @Test
    fun `over the list, a picked photo is there again, and its copy goes once the user leaves the chat`() {
        show(savedState = null)
        keepsPhoto()
    }

    @Test
    @Config(qualifiers = "w840dp-h891dp-xxhdpi")
    fun `beside the list, after another chat, it is there again, and its copy goes once the user leaves the chat`() {
        show(savedState = null)
        open(GRACE_TITLE)
        await(hasContentDescription(ChatsScript.olderMessage.getValue(ChatsScript.GRACE), substring = true))
        keepsPhoto()
    }

    @Test
    fun `in the tab of a forum's topic it is there again, once the tabs have loaded`() {
        ForumScript(tdlib, showsTabs = true)
        show(savedState = null)
        keepsPhoto(chat = ForumScript.TITLE, tab = ForumScript.TOPIC_NAME)
    }

    @Test
    fun `turned on its side meanwhile, the phone shows it beside the list`() {
        show(savedState = null)
        keepsPhoto(comesBackIn = "w914dp-h411dp-land-xxhdpi")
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
        pickPhoto()
        await(photo)
        val copies = copies()
        assertEquals("Copies: $copies", 1, copies.size)

        destroyAndComeBack(comesBackIn)

        await(photo)
        assertEquals(copies, copies())

        // The preview, then the chat.
        repeat(2) { back() }
        composeRule.waitUntil("the copy is deleted", TIMEOUT_MILLIS) { copies().isEmpty() }
    }

    private fun open(chat: String) {
        val row = hasContentDescription(chat, substring = true) and hasClickAction()
        await(row)
        // On its title: a forum's topics below it open on their own.
        composeRule.onNode(row).performTouchInput { click(Offset(centerX, height * TITLE_LINE)) }
    }

    private fun show(savedState: Bundle?) {
        activity = Robolectric.buildActivity(HiltTestActivity::class.java)
        if (savedState == null) activity.setup() else activity.setup(savedState)
        activity.get().setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides gallery.owner) {
                PingogramTheme(dynamicColor = false) {
                    PingogramApp(uiState = MainActivityUiState.SignedIn, navController = rememberNavController())
                }
            }
        }
    }

    /** Android destroys the activity in the background, not finishing it, and the user opens the app again. */
    private fun destroyAndComeBack(window: String?) {
        val live = Bundle()
        activity.pause().stop().saveInstanceState(live)
        val savedState = live.parcelled()
        assertFalse(activity.get().isFinishing)
        activity.destroy()
        composeRule.waitForIdle()
        window?.let(RuntimeEnvironment::setQualifiers)
        show(savedState)
    }

    /** This state as Android hands it to the next activity: a copy, which shares nothing with the one destroyed. */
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

    /** Picks a photo from the gallery through the composer's attach menu. */
    private fun pickPhoto() {
        Robolectric.setupContentProvider(GalleryProvider::class.java, GalleryProvider.AUTHORITY)
        click(hasContentDescription(string(ChatR.string.attach)))
        click(hasContentDescription(string(ChatR.string.attach_gallery)))
        composeRule.waitUntil(TIMEOUT_MILLIS) { gallery.launchesOf<PickMultipleVisualMedia>().isNotEmpty() }
        composeRule.runOnUiThread {
            gallery.answer(gallery.launchesOf<PickMultipleVisualMedia>().single(), listOf(GalleryProvider.PHOTO))
        }
    }

    private fun back() {
        composeRule.runOnUiThread { activity.get().onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    /** The app's own copies of what was picked. */
    private fun copies(): Set<String> =
        File(RuntimeEnvironment.getApplication().cacheDir, "uploads").list().orEmpty().toSet()

    private fun click(matcher: SemanticsMatcher) {
        await(matcher)
        composeRule.onNode(matcher).performClick()
    }

    /** Waits for [matcher]: the screens get their state, and the photo its picture, from background dispatchers. */
    private fun await(matcher: SemanticsMatcher) =
        composeRule.waitUntil("${matcher.description} shows", TIMEOUT_MILLIS) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }

    /** The photo of the attach preview, by its "Edit" button. */
    private val photo get() = hasContentDescription(string(ChatR.string.attach_edit, "Photo 1 of 1"))

    private fun string(
        @StringRes id: Int,
        vararg arguments: Any,
    ): String = RuntimeEnvironment.getApplication().getString(id, *arguments)

    private companion object {
        /** Where a row's title is, as a share of its height. */
        const val TITLE_LINE = 0.2f

        const val TIMEOUT_MILLIS = 10_000L
    }
}
