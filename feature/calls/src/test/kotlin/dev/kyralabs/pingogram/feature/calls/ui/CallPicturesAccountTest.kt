package dev.kyralabs.pingogram.feature.calls.ui

import android.content.ComponentName
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.allowHardware
import coil3.serviceLoaderEnabled
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.ProfilePhoto
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImage
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImageKeyer
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.calls.ui.invite.InvitePeopleContent
import dev.kyralabs.pingogram.feature.calls.ui.invite.InvitePeoplePreviewStates
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Which account a call's screens ask for their people's pictures: the call's ([LocalCallPictureAccount]) wherever one
 * shows, on the call's screen, the voice chat's rows and tiles, a live story's header, the comments and "Add people".
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class CallPicturesAccountTest {
    @get:Rule(order = 0)
    val activityRegistration =
        object : ExternalResource() {
            override fun before() {
                val application = RuntimeEnvironment.getApplication()
                shadowOf(application.packageManager)
                    .addActivityIfNotPresent(ComponentName(application, ComponentActivity::class.java))
            }
        }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    /** Every picture Coil was asked for. */
    private val asked = mutableListOf<TdlibFileImage>()
    private val photo = ProfilePhoto(FileRef(7, 0), FileRef(8, 0), minithumbnail = null)

    @OptIn(DelicateCoilApi::class)
    @Before
    fun recordPictures() {
        val picture = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).asImage()
        val fetcher = Fetcher { ImageFetchResult(picture, isSampled = false, DataSource.DISK) }
        SingletonImageLoader.setUnsafe(
            ImageLoader
                .Builder(ApplicationProvider.getApplicationContext())
                .components {
                    add(TdlibFileImageKeyer())
                    add(
                        Fetcher.Factory<TdlibFileImage> { data, _, _ ->
                            asked += data
                            fetcher
                        },
                    )
                }.memoryCache { null }
                .allowHardware(false)
                // Loads run where the caller is, on the main looper the compose rule idles.
                .coroutineContext(Dispatchers.Main.immediate)
                .interceptorCoroutineContext(EmptyCoroutineContext)
                .fetcherCoroutineContext(EmptyCoroutineContext)
                .decoderCoroutineContext(EmptyCoroutineContext)
                .serviceLoaderEnabled(false)
                .build(),
        )
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun reset() = SingletonImageLoader.reset()

    @Test
    fun `the call's screen asks the call's account for the person's picture`() =
        assertAskedOfTheCall { CallScreen(call, {}, {}, {}, {}) }

    @Test
    fun `the voice chat's rows ask the call's account`() =
        assertAskedOfTheCall { GroupCallScreen(voiceChat, {}, {}, {}, {}) }

    @Test
    fun `the tiles beside the comments ask the call's account`() =
        assertAskedOfTheCall {
            GroupCallScreen(voiceChat, {}, {}, {}, {}, comments = previewComments(GroupCallPreviewStates.comments))
        }

    @Test
    fun `a live story's header asks the call's account`() =
        assertAskedOfTheCall {
            val story = GroupCallPreviewStates.liveStory
            GroupCallScreen(story.copy(chat = story.chat.copy(photo = photo)), {}, {}, {}, {})
        }

    @Test
    fun `the comments ask the call's account`() =
        assertAskedOfTheCall {
            val comments = GroupCallPreviewStates.comments
            val withPictures = comments.comments.map { it.copy(photo = photo) }.toPersistentList()
            val host = previewComments(comments.copy(comments = withPictures))
            GroupCallScreen(GroupCallPreviewStates.connected, {}, {}, {}, {}, comments = host)
        }

    @Test
    fun `the people to add ask the call's account`() =
        assertAskedOfTheCall {
            val contacts = InvitePeoplePreviewStates.contacts
            val withPictures = contacts.candidates.map { it.copy(photo = photo) }.toPersistentList()
            InvitePeopleContent(contacts.copy(candidates = withPictures), query = "", onEvent = {})
        }

    @Test
    fun `a call of the shown account names no account, so its pictures share the shown account's cache`() {
        show(account = null) { CallScreen(call, {}, {}, {}, {}) }

        assertEquals(setOf<Int?>(null), asked.map { it.account }.toSet())
    }

    private val call = CallPreviewStates.connected.copy(person = CallPerson(42, "Ada Lovelace", photo))
    private val people =
        GroupCallPreviewStates.connected.participants
            .map { it.copy(photo = photo) }
            .toPersistentList()
    private val voiceChat = GroupCallPreviewStates.connected.copy(participants = people)

    private fun assertAskedOfTheCall(content: @Composable () -> Unit) {
        show(account = CALL_ACCOUNT, content)

        assertEquals(setOf<Int?>(CALL_ACCOUNT), asked.map { it.account }.toSet())
    }

    private fun show(
        account: Int?,
        content: @Composable () -> Unit,
    ) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalCallPictureAccount provides account, content)
            }
        }
        composeRule.waitForIdle()
    }

    private companion object {
        /** The slot of the call's account, which is not the one the screens show. */
        const val CALL_ACCOUNT = 1
    }
}
