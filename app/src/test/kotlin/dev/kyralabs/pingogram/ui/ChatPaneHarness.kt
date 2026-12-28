package dev.kyralabs.pingogram.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Parcel
import android.provider.MediaStore
import androidx.activity.BackEventCompat
import androidx.activity.ComponentDialog
import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.core.content.IntentCompat
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltTestApplication
import dev.kyralabs.pingogram.MainActivity
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import dev.kyralabs.pingogram.feature.chat.R as ChatR

/**
 * What the tests of the Chats tab's conversation share as its window comes and goes: the app's own activity on
 * [ChatsScript]'s chats, [turned][turn] or [destroyed by Android][destroyAndComeBack], and what the user does in it.
 * The gallery and the camera are other apps, which answer when the test says so.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = UPRIGHT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class ChatPaneHarness {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val providerPaths = ProviderPathsForgotten()

    /** Runs the frames of the activities the test starts itself. */
    @get:Rule(order = 2)
    val composeRule = createEmptyComposeRule()

    protected val tdlib =
        FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready)
            .also(ChatsScript::install)

    protected lateinit var activity: ActivityController<MainActivity>
        private set

    @Before
    fun allowTheCamera() {
        val application = RuntimeEnvironment.getApplication()
        shadowOf(application).grantPermissions(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.POST_NOTIFICATIONS,
        )
        shadowOf(application.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, true)
        hiltRule.inject()
    }

    @After
    fun closeTheApp() {
        activity.pause().stop().destroy()
    }

    protected fun start(savedState: Bundle? = null) {
        activity = Robolectric.buildActivity(MainActivity::class.java)
        if (savedState == null) activity.setup() else activity.setup(savedState)
        Robolectric.setupContentProvider(GalleryProvider::class.java, GalleryProvider.AUTHORITY)
    }

    /** Turns the phone to the [window], which the activity takes as a change of its configuration. */
    protected fun turn(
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

    /**
     * Android destroys the activity in the background, not finishing it, and the user opens the app again, in the
     * [window] if not null.
     */
    protected fun destroyAndComeBack(window: String? = null) {
        val live = Bundle()
        activity.pause().stop().saveInstanceState(live)
        val savedState = live.parcelled()
        assertFalse(activity.get().isFinishing)
        activity.destroy()
        composeRule.waitForIdle()
        window?.let(RuntimeEnvironment::setQualifiers)
        start(savedState)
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

    protected fun open(chat: String) {
        await(rowOf(chat))
        tap(chat)
    }

    /** Taps the row of [chat] on its title: a forum's topics below it open on their own. */
    protected fun tap(chat: String) {
        composeRule.onNode(rowOf(chat)).performTouchInput { click(Offset(centerX, height * TITLE_LINE)) }
    }

    /** Picks [count] photos from the gallery through the composer's attach menu. */
    protected fun pickPhotos(count: Int = 2) {
        click(hasContentDescription(string(ChatR.string.attach)))
        click(hasContentDescription(string(ChatR.string.attach_gallery)))
        val picker = awaitLaunch { it.action != MediaStore.ACTION_IMAGE_CAPTURE }
        val picked = ClipData.newRawUri(null, GalleryProvider.PHOTO)
        repeat(count - 1) {
            picked.addItem(ClipData.Item(Uri.parse("content://${GalleryProvider.AUTHORITY}/${it + 2}")))
        }
        answer(picker, Intent().also { it.clipData = picked })
        await(photo(1, of = count))
    }

    protected fun openTheCamera() {
        click(hasContentDescription(string(ChatR.string.attach)))
        click(hasContentDescription(string(ChatR.string.attach_camera)))
        camera = awaitLaunch { it.action == MediaStore.ACTION_IMAGE_CAPTURE }
    }

    /** The camera app writes its photo to where it was asked to, and answers. */
    protected fun takePhoto() {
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

    /** Closes the attach preview, which the first back may only make smaller, then the chat. */
    protected fun leaveTheChat() {
        composeRule.waitUntil("the preview is closed", TIMEOUT_MILLIS) {
            val isClosed = openSheet() == null
            if (!isClosed) back()
            isClosed
        }
        back()
    }

    /** Goes back as the system does: to the open sheet or dialog, a window of its own, else to the activity. */
    protected fun back() {
        composeRule.runOnUiThread { (openSheet() ?: activity.get()).onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun openSheet(): ComponentDialog? =
        (ShadowDialog.getLatestDialog() as? ComponentDialog)?.takeIf { it.isShowing }

    protected fun awaitNoCopies() =
        composeRule.waitUntil("the copies are deleted, not ${copies()}", TIMEOUT_MILLIS) {
            composeRule.waitForIdle()
            copies().isEmpty()
        }

    /** The app's own copies of what was picked, what was recorded, and the camera's files. */
    protected fun copies(): Set<String> =
        listOf("uploads", "camera")
            .flatMap { File(RuntimeEnvironment.getApplication().cacheDir, it).list().orEmpty().toList() }
            .toSet()

    protected fun type(
        field: String,
        text: String,
    ) {
        val matcher = hasSetTextAction() and (hasText(field) or hasContentDescription(field))
        await(matcher)
        composeRule.onNode(matcher).performTextInput(text)
    }

    protected fun click(matcher: SemanticsMatcher) {
        await(matcher)
        composeRule.onNode(matcher).performClick()
    }

    /** Waits for [matcher]: the screens get their state, and the photo its picture, from background dispatchers. */
    protected fun await(matcher: SemanticsMatcher) =
        composeRule.waitUntil("${matcher.description} shows", TIMEOUT_MILLIS) { shows(matcher) }

    protected fun awaitNone(matcher: SemanticsMatcher) =
        composeRule.waitUntil("${matcher.description} is gone", TIMEOUT_MILLIS) { !shows(matcher) }

    protected fun shows(matcher: SemanticsMatcher) = composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    /** The row of the chat or topic [name], which it says first: a forum's own row names its topics too. */
    protected fun rowOf(name: String) =
        SemanticsMatcher("row of $name") { node ->
            val descriptions = node.config.getOrNull(SemanticsProperties.ContentDescription)
            descriptions.orEmpty().any { it.startsWith("$name,") }
        } and isListRow()

    /** The older message of [chat], which shows only in its conversation. */
    protected fun messageOf(chat: Long) =
        hasContentDescription(ChatsScript.olderMessage.getValue(chat), substring = true)

    /** A photo of the attach preview, by its "Edit" button. */
    protected fun photo(
        number: Int,
        of: Int,
    ) = hasContentDescription(string(ChatR.string.attach_edit, "Photo $number of $of"))

    protected fun string(
        @StringRes id: Int,
        vararg arguments: Any,
    ): String = RuntimeEnvironment.getApplication().getString(id, *arguments)

    /** Swipes back halfway, and holds the finger there. */
    protected fun holdBackGesture() =
        composeRule.runOnUiThread {
            val dispatcher = activity.get().onBackPressedDispatcher
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 0f, HALF, BackEventCompat.EDGE_LEFT))
        }

    protected fun cancelBackGesture() =
        composeRule.runOnUiThread { activity.get().onBackPressedDispatcher.dispatchOnBackCancelled() }

    /** Runs [count] frames, for a test that has stopped the clock ([stopTheClock]). */
    protected fun frames(count: Int) =
        repeat(count) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }

    /** From here on, only [frames] runs frames, until [letTheClockRun]. */
    protected fun stopTheClock() {
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    protected fun letTheClockRun() {
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
    }

    protected companion object {
        const val TIMEOUT_MILLIS = 10_000L

        /** Where a row's title is, as a share of its height. */
        private const val TITLE_LINE = 0.2f
        private const val HALF = 0.5f
    }
}

/** A phone held upright: one pane. */
internal const val UPRIGHT = "w411dp-h914dp-port-xxhdpi"

/** The same phone on its side, wide enough for two panes: 840 dp and more, though a phone's height. */
internal const val ON_ITS_SIDE = "w914dp-h411dp-land-xxhdpi"
