package dev.kyralabs.pingogram.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.core.content.IntentCompat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.MainActivity
import dev.kyralabs.pingogram.core.notifications.NotificationIntents
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.ui.ChatsScript.ADA_TITLE
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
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
import java.io.File
import dev.kyralabs.pingogram.feature.chat.R as ChatR

/**
 * A phone whose window is wide enough for two panes on its side, turned while a chat opened from the chat list is
 * open: the chat moves between over the list and beside it with what its attach menu holds, and leaving it then deletes
 * the files.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = UPRIGHT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatPaneTurnedTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val providerPaths = ProviderPathsForgotten()

    /** Runs the frames of the activity the test starts itself. */
    @get:Rule(order = 2)
    val composeRule = createEmptyComposeRule()

    private val tdlib =
        FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready)
            .also(ChatsScript::install)

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    private lateinit var activity: ActivityController<MainActivity>

    @Before
    fun allowTheCamera() {
        val application = shadowOf(RuntimeEnvironment.getApplication())
        application.grantPermissions(Manifest.permission.CAMERA, Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(RuntimeEnvironment.getApplication().packageManager)
            .setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, true)
        hiltRule.inject()
    }

    @After
    fun closeTheApp() {
        activity.pause().stop().destroy()
    }

    @Test
    fun `two picked photos and their caption stay each way, and the copies go once the user leaves the chat`() {
        start()
        open(ADA_TITLE)
        pickPhotos()
        type(string(ChatR.string.attach_caption), CAPTION)
        val copies = copies()
        assertEquals("Copies: $copies", 2, copies.size)

        listOf(ON_ITS_SIDE, UPRIGHT).forEach { window ->
            turn(window)

            await(photo(1, of = 2))
            await(hasText(CAPTION))
            assertEquals("In $window", copies, copies())
        }

        turn(ON_ITS_SIDE)
        leaveTheChat()
        awaitNoCopies()
    }

    @Test
    fun `a half filled poll form stays each way, also in a topic opened in the pane`() {
        // Private chats have no polls.
        ForumScript(tdlib)
        start()
        open(ForumScript.TITLE)
        click(rowOf(ForumScript.TOPIC_NAME))
        click(hasContentDescription(string(ChatR.string.attach)))
        click(hasContentDescription(string(ChatR.string.attach_poll)))
        type(string(ChatR.string.poll_question), QUESTION)
        type(string(ChatR.string.poll_option, 1), OPTION)

        listOf(ON_ITS_SIDE, UPRIGHT).forEach { window ->
            turn(window)

            await(hasText(QUESTION))
            await(hasText(OPTION))
        }
    }

    @Test
    fun `a photo taken by the camera while the phone turned is there`() {
        start()
        open(ADA_TITLE)
        openTheCamera()
        activity.pause().stop()
        turn(ON_ITS_SIDE)
        activity.restart().start()
        composeRule.waitForIdle()

        takePhoto()
        activity.resume()

        await(photo(1, of = 1))
        leaveTheChat()
        awaitNoCopies()
    }

    @Test
    @Config(qualifiers = ON_ITS_SIDE)
    fun `it is there too where the camera answers before the first frame, and turned back`() {
        start()
        open(ADA_TITLE)
        openTheCamera()
        activity.pause().stop()
        turn(UPRIGHT, waits = false)
        activity.restart().start()
        takePhoto()
        activity.resume()

        await(photo(1, of = 1))
        leaveTheChat()
        awaitNoCopies()
    }

    @Test
    fun `a topic opened in the pane stays open with its photos each way`() {
        ForumScript(tdlib)
        start()
        open(ForumScript.TITLE)
        click(rowOf(ForumScript.TOPIC_NAME))
        pickPhotos()
        val copies = copies()

        listOf(ON_ITS_SIDE, UPRIGHT).forEach { window ->
            turn(window)

            await(photo(1, of = 2))
            assertEquals("In $window", copies, copies())
        }

        // The preview, then the topic, back to the group's topics.
        repeat(2) { back() }
        await(rowOf(ForumScript.TOPIC_NAME))
        awaitNoCopies()
    }

    @Test
    fun `another chat opened after the phone turned never gets the photos`() {
        start()
        open(ADA_TITLE)
        pickPhotos()
        turn(ON_ITS_SIDE)
        await(photo(1, of = 2))

        val notification =
            checkNotNull(NotificationIntents.openChat(RuntimeEnvironment.getApplication(), ChatsScript.GRACE))
        composeRule.runOnUiThread { activity.newIntent(notification) }

        await(hasContentDescription(ChatsScript.olderMessage.getValue(ChatsScript.GRACE), substring = true))
        awaitNoCopies()
        composeRule.onNode(photo(1, of = 2)).assertDoesNotExist()
    }

    private fun start() {
        activity = Robolectric.buildActivity(MainActivity::class.java).setup()
        Robolectric.setupContentProvider(GalleryProvider::class.java, GalleryProvider.AUTHORITY)
    }

    /** Turns the phone to the [window], which the activity takes as a change of its configuration. */
    private fun turn(
        window: String,
        waits: Boolean = true,
    ) {
        val before = activity.get()
        RuntimeEnvironment.setQualifiers(window)
        composeRule.runOnUiThread {
            activity.configurationChange(RuntimeEnvironment.getApplication().resources.configuration)
        }
        if (waits) composeRule.waitForIdle()
        assertSame("The activity stays", before, activity.get())
    }

    private fun open(chat: String) {
        val row = rowOf(chat)
        await(row)
        // On its title: a forum's topics below it open on their own.
        composeRule.onNode(row).performTouchInput { click(Offset(centerX, height * TITLE_LINE)) }
    }

    /** Picks two photos from the gallery through the composer's attach menu. */
    private fun pickPhotos() {
        click(hasContentDescription(string(ChatR.string.attach)))
        click(hasContentDescription(string(ChatR.string.attach_gallery)))
        val picker = awaitLaunch { it.action != MediaStore.ACTION_IMAGE_CAPTURE }
        val picked = ClipData.newRawUri(null, GalleryProvider.PHOTO)
        picked.addItem(ClipData.Item(Uri.parse("content://${GalleryProvider.AUTHORITY}/2")))
        answer(picker, Intent().also { it.clipData = picked })
        await(photo(1, of = 2))
    }

    private fun openTheCamera() {
        click(hasContentDescription(string(ChatR.string.attach)))
        click(hasContentDescription(string(ChatR.string.attach_camera)))
        camera = awaitLaunch { it.action == MediaStore.ACTION_IMAGE_CAPTURE }
    }

    /** The camera app writes its photo to where it was asked to, and answers. */
    private fun takePhoto() {
        val target = checkNotNull(IntentCompat.getParcelableExtra(camera, MediaStore.EXTRA_OUTPUT, Uri::class.java))
        val resolver = RuntimeEnvironment.getApplication().contentResolver
        checkNotNull(resolver.openOutputStream(target)).use { output ->
            checkNotNull(resolver.openInputStream(GalleryProvider.PHOTO)).use { it.copyTo(output) }
        }
        answer(camera, null)
    }

    private lateinit var camera: Intent

    private fun awaitLaunch(matches: (Intent) -> Boolean): Intent {
        var launched: Intent? = null
        composeRule.waitUntil("another app opens", TIMEOUT_MILLIS) {
            composeRule.waitForIdle()
            launched = launched ?: shadowOf(activity.get()).nextStartedActivityForResult?.intent?.takeIf(matches)
            launched != null
        }
        return checkNotNull(launched)
    }

    private fun answer(
        launched: Intent,
        data: Intent?,
    ) = composeRule.runOnUiThread { shadowOf(activity.get()).receiveResult(launched, Activity.RESULT_OK, data) }

    /** Closes the preview, then the chat. */
    private fun leaveTheChat() = repeat(2) { back() }

    private fun back() {
        composeRule.runOnUiThread { activity.get().onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun awaitNoCopies() =
        composeRule.waitUntil("the copies are deleted, not ${copies()}", TIMEOUT_MILLIS) {
            composeRule.waitForIdle()
            copies().isEmpty()
        }

    /** The app's own copies of what was picked, and the camera's files. */
    private fun copies(): Set<String> =
        listOf("uploads", "camera")
            .flatMap { File(RuntimeEnvironment.getApplication().cacheDir, it).list().orEmpty().toList() }
            .toSet()

    private fun type(
        field: String,
        text: String,
    ) {
        val matcher = hasSetTextAction() and (hasText(field) or hasContentDescription(field))
        await(matcher)
        composeRule.onNode(matcher).performTextInput(text)
    }

    private fun click(matcher: SemanticsMatcher) {
        await(matcher)
        composeRule.onNode(matcher).performClick()
    }

    /** Waits for [matcher]: the screens get their state, and the photo its picture, from background dispatchers. */
    private fun await(matcher: SemanticsMatcher) =
        composeRule.waitUntil("${matcher.description} shows", TIMEOUT_MILLIS) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }

    /** The row of the chat or topic [name]. */
    private fun rowOf(name: String) = hasContentDescription(name, substring = true) and hasClickAction()

    /** A photo of the attach preview, by its "Edit" button. */
    private fun photo(
        number: Int,
        of: Int,
    ) = hasContentDescription(string(ChatR.string.attach_edit, "Photo $number of $of"))

    private fun string(
        @StringRes id: Int,
        vararg arguments: Any,
    ): String = RuntimeEnvironment.getApplication().getString(id, *arguments)

    private companion object {
        const val CAPTION = "Both from the moth"
        const val QUESTION = "Which relay?"
        const val OPTION = "Relay 70"

        /** Where a row's title is, as a share of its height. */
        const val TITLE_LINE = 0.2f

        const val TIMEOUT_MILLIS = 10_000L
    }
}

private const val UPRIGHT = "w411dp-h914dp-port-xxhdpi"

/** Two panes' width, 840 dp and more, though a phone's height. */
private const val ON_ITS_SIDE = "w914dp-h411dp-land-xxhdpi"
