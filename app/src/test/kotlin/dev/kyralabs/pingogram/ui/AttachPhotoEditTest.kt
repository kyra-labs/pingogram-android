package dev.kyralabs.pingogram.ui

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.BackEventCompat
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.MainActivityUiState
import dev.kyralabs.pingogram.core.navigation.ChatRoute
import dev.kyralabs.pingogram.core.navigation.ChatsRoute
import dev.kyralabs.pingogram.core.navigation.PhotoEditorRoute
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.FakeActivityResultRegistry
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.ui.ChatsScript.ADA
import dev.kyralabs.pingogram.ui.ChatsScript.ADA_TITLE
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import dev.kyralabs.pingogram.feature.chat.R as ChatR
import dev.kyralabs.pingogram.feature.media.R as MediaR

/**
 * Editing a photo of the attach preview through the app's own graph (`docs/adr/0054-photo-editor.md` §3): "Edit" opens
 * the photo editor, which leaves the edit in the saved state of the back-stack entry under it, and the conversation
 * drawn in that entry reads it there and shows the photo edited. Both where the conversation has an entry of its own
 * and where it is the Chats tab's, over the list or beside it: its view model is then in no entry, and must outlive the
 * editor covering the tab, as the photo's copy goes with it. The view models and repositories are the real ones, on a
 * [FakeTdlibClient]; the gallery is a [GalleryProvider].
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AttachPhotoEditTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val activityRegistration = ActivityRegistration(HiltTestActivity::class.java)

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<HiltTestActivity>()

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient =
        FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready)
            .also(ChatsScript::install)

    private val gallery = FakeActivityResultRegistry()
    private lateinit var navController: NavHostController

    @Test
    fun `in a pushed conversation, the edit reaches the photo of the attach preview`() {
        setApp()
        composeRule.runOnUiThread { navController.navigate(ChatRoute(chatId = ADA)) }

        pickPhoto()
        openEditor()
        rotateInEditor()

        await(hasContentDescription(string(ChatR.string.attach_item_edited, PHOTO)))
        assertTrue(navController.currentDestination!!.hasRoute<ChatRoute>())
    }

    @Test
    fun `over the list, the edit reaches the photo of the attach preview`() {
        setApp()
        click(hasContentDescription(ADA_TITLE, substring = true) and hasClickAction())

        pickPhoto()
        openEditor()
        rotateInEditor()

        await(hasContentDescription(string(ChatR.string.attach_item_edited, PHOTO)))
        assertTrue(navController.currentDestination!!.hasRoute<ChatsRoute>())
    }

    @Test
    @Config(qualifiers = "w840dp-h891dp-xxhdpi")
    fun `beside the list, the edit reaches the photo of the attach preview`() {
        setApp()
        click(hasContentDescription(ADA_TITLE, substring = true) and hasClickAction())

        pickPhoto()
        openEditor()
        rotateInEditor()

        await(hasContentDescription(string(ChatR.string.attach_item_edited, PHOTO)))
        assertTrue(navController.currentDestination!!.hasRoute<ChatsRoute>())
    }

    @Test
    fun `over the list, the edit reaches the photo after a back swipe from the editor was cancelled`() {
        setApp()
        click(hasContentDescription(ADA_TITLE, substring = true) and hasClickAction())

        pickPhoto()
        openEditor()
        cancelBackSwipe()
        rotateInEditor()

        await(hasContentDescription(string(ChatR.string.attach_item_edited, PHOTO)))
    }

    @Test
    @Config(qualifiers = "w840dp-h891dp-xxhdpi")
    fun `beside the list, the edit reaches the photo after a back swipe from the editor was cancelled`() {
        setApp()
        click(hasContentDescription(ADA_TITLE, substring = true) and hasClickAction())

        pickPhoto()
        openEditor()
        cancelBackSwipe()
        rotateInEditor()

        await(hasContentDescription(string(ChatR.string.attach_item_edited, PHOTO)))
    }

    private fun setApp() =
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides gallery.owner) {
                PingogramTheme(dynamicColor = false) {
                    PingogramApp(
                        uiState = MainActivityUiState.SignedIn,
                        navController = rememberNavController().also { navController = it },
                    )
                }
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

    /** Opens the photo editor on the picked photo, and waits until it covers the conversation. */
    private fun openEditor() {
        click(hasContentDescription(string(ChatR.string.attach_edit, PHOTO)))
        await(hasContentDescription(string(MediaR.string.photo_editor_rotate)))
        awaitNone(composer)
        assertTrue(navController.currentDestination!!.hasRoute<PhotoEditorRoute>())
    }

    /** Swipes back halfway, until the conversation shows under the editor, and lets the editor return. */
    private fun cancelBackSwipe() {
        val dispatcher = composeRule.activity.onBackPressedDispatcher
        composeRule.runOnUiThread {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 0f, HALF_GESTURE, BackEventCompat.EDGE_LEFT))
        }
        await(composer)
        composeRule.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
        awaitNone(composer)
        assertTrue(navController.currentDestination!!.hasRoute<PhotoEditorRoute>())
    }

    /** Turns the photo in the editor and taps "Done". */
    private fun rotateInEditor() {
        click(hasContentDescription(string(MediaR.string.photo_editor_rotate)))
        click(hasText(string(MediaR.string.photo_editor_done)) and isEnabled())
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

    private fun awaitNone(matcher: SemanticsMatcher) =
        composeRule.waitUntil("${matcher.description} is gone", TIMEOUT_MILLIS) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty()
        }

    /** The attach button of the conversation's composer: it is there while the conversation is composed. */
    private val composer get() = hasContentDescription(string(ChatR.string.attach))

    private fun string(
        @StringRes id: Int,
        vararg arguments: Any,
    ): String = RuntimeEnvironment.getApplication().getString(id, *arguments)

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
        const val PHOTO = "Photo 1 of 1"
        const val HALF_GESTURE = 0.5f
    }
}

/** Another app's gallery: one small JPEG, by its type and without a name. */
private class GalleryProvider : ContentProvider() {
    override fun onCreate() = true

    override fun getType(uri: Uri) = "image/jpeg"

    override fun openFile(
        uri: Uri,
        mode: String,
    ): ParcelFileDescriptor {
        val file = checkNotNull(context).cacheDir.resolve("gallery.jpg")
        val picture = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri? = null

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<String>?,
    ) = 0

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<String>?,
    ) = 0

    companion object {
        const val AUTHORITY = "gallery"
        val PHOTO: Uri = Uri.parse("content://$AUTHORITY/1")
        private const val WIDTH = 80
        private const val HEIGHT = 60
        private const val QUALITY = 100
    }
}
