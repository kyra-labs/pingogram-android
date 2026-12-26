package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.AdvertisementSponsor
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.Photo
import dev.kyralabs.pingogram.core.domain.model.SponsoredMessage
import dev.kyralabs.pingogram.core.domain.model.SponsoredMessages
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.CHANNEL_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.SUPERGROUP_ID
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.supergroup
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.text
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A conversation left while its list was scrolled up a little, on the screen with its view model: opened again, as the
 * channel is when its comments close, it shows the same messages at the same place, from its first layout on, also
 * while its newest message is still on screen (issue #1825). At the very bottom it opens at the newest message.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatScrolledPlaceTest : ChatViewModelHarness() {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testScope = TestScope()
    private lateinit var listState: LazyListState
    private var viewModel: ChatViewModel? by mutableStateOf(null)
    private var width by mutableStateOf(PORTRAIT)
    private var fontScale by mutableFloatStateOf(1f)
    private var isContentSet = false

    /** Where each entry was in every layout since the conversation last opened, by key. */
    private val layouts = mutableListOf<Map<Any, Int>>()

    /** Where each entry on screen is now, from the bottom, by key. */
    private val places get() = listState.layoutInfo.visibleItemsInfo.associate { it.key to it.offset }

    private fun post(
        id: Long,
        text: String = "Post $id\nwith a second line",
    ) = message(id, chatId = CHANNEL_CHAT, content = MessageContent.Text(text(text), linkPreview = null))

    private val posts = (1L..POSTS).map { post(it) }

    /** Every load brings a sponsored message, placed below the last post. */
    private fun showSponsored() {
        val message =
            SponsoredMessage(
                id = 100,
                isRecommended = false,
                canBeReported = true,
                title = "Sponsor",
                content = MessageContent.Text(text("Ad"), linkPreview = null),
                sponsor = AdvertisementSponsor("https://example.com", photo = null, info = ""),
                buttonText = "Open",
                accentColorId = 0,
                additionalInfo = "",
            )
        sponsored.onLoad = { Outcome.Success(SponsoredMessages(persistentListOf(message), messagesBetween = 0)) }
    }

    private fun setPosts(
        posts: List<Message>,
        unread: Int = 0,
    ) {
        chats.setChats(
            chat(id = CHANNEL_CHAT, type = ChatType.Supergroup(SUPERGROUP_ID, isChannel = true), unreadCount = unread)
                .copy(lastMessage = posts.last(), lastReadInboxMessageId = posts[posts.lastIndex - unread].id),
        )
        groups.supergroupMap.value = mapOf(SUPERGROUP_ID to supergroup(10, isChannel = true))
        messages.setHistory(CHANNEL_CHAT, history(*posts.toTypedArray()))
    }

    /** Opens the channel with a view model of its own, as the detail pane does each time it shows it. */
    private fun open(handle: SavedStateHandle = SavedStateHandle()) {
        layouts.clear()
        viewModel = with(testScope) { viewModel(CHANNEL_CHAT, handle = handle) }
        if (!isContentSet) setContent()
        isContentSet = true
        viewModel?.onEvent(ChatEvent.Started)
        settle()
    }

    private fun leave() {
        val left = checkNotNull(viewModel)
        viewModel = null
        settle()
        left.onEvent(ChatEvent.Stopped)
        clear(left)
    }

    private fun setContent() =
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                PingogramTheme(dynamicColor = false) {
                    Box(Modifier.width(width)) { viewModel?.let { key(it) { Conversation(it) } } }
                }
            }
        }

    @Composable
    private fun Conversation(viewModel: ChatViewModel) {
        val state by viewModel.uiState.collectAsState()
        val list = rememberLazyListState().also { listState = it }
        LaunchedEffect(list) {
            snapshotFlow { places }.collect { if (it.isNotEmpty()) layouts += it }
        }
        ChatScreen(state = state, onEvent = viewModel::onEvent, onBack = {}, listState = list)
    }

    private fun settle() =
        repeat(ROUNDS) {
            testScope.runCurrent()
            composeRule.waitForIdle()
        }

    private fun scrollUp(by: Float) {
        composeRule.runOnIdle { listState.dispatchRawDelta(by) }
        settle()
    }

    /** The channel shows what it showed at [before], and never anything else since it opened. */
    private fun assertStillAt(before: Map<Any, Int>) {
        assertEquals(before, places)
        assertEquals(setOf(before), layouts.toSet())
    }

    private fun assertAtNewest(id: Long) {
        assertFalse(listState.canScrollBackward)
        assertEquals(
            id,
            listState.layoutInfo.visibleItemsInfo
                .first()
                .key,
        )
    }

    @Test
    fun `scrolled up a little, it opens again exactly there`() {
        setPosts(posts)
        open()
        scrollUp(by = 30f)
        val before = places
        assertTrue("The newest post is still on screen", POSTS in before)

        leave()
        open()

        assertStillAt(before)
    }

    @Test
    fun `left in the middle of a scroll, it opens again where the scroll was`() {
        setPosts(posts)
        open()
        composeRule.onNodeWithTag(MESSAGE_LIST_TEST_TAG).performTouchInput {
            down(center)
            moveBy(center.copy(x = 0f, y = 90f))
        }
        settle()
        assertTrue(listState.isScrollInProgress)
        val before = places

        leave()
        open()

        assertStillAt(before)
    }

    @Test
    fun `at the very bottom, it opens again at the newest, whatever came since`() {
        setPosts(posts)
        open()

        leave()
        setPosts(posts + (POSTS + 1..POSTS + MANY).map { post(it) })
        open()

        assertAtNewest(POSTS + MANY)
    }

    @Test
    fun `something new and unread still wins`() {
        setPosts(posts)
        open()
        scrollUp(by = 30f)

        leave()
        setPosts(posts + (POSTS + 1..POSTS + MANY).map { post(it) }, unread = MANY)
        open()

        assertEquals(AnchorTarget.Unread, viewModel?.anchor?.target)
    }

    @Test
    fun `a post taller than the screen opens again at the same lines`() {
        setPosts(posts + post(POSTS + 1, TALL))
        open()
        scrollUp(by = 700f)
        val before = places
        assertEquals("Only the tall post is on screen", setOf(POSTS + 1), before.keys)

        leave()
        open()

        assertStillAt(before)
    }

    @Test
    fun `an album opens again where it was`() {
        val photo =
            MessageContent.Photo(
                photo = Photo(sizes = persistentListOf(), minithumbnail = null),
                caption = text(""),
                hasSpoiler = false,
                isSecret = false,
                showCaptionAboveMedia = false,
            )
        val album =
            (POSTS + 1..POSTS + 3).map { message(it, chatId = CHANNEL_CHAT, content = photo, mediaAlbumId = 9) }
        setPosts(posts + album)
        open()
        scrollUp(by = 40f)
        val before = places

        leave()
        open()

        assertStillAt(before)
    }

    @Test
    fun `with the last post deleted meanwhile, the one before it ends at the bottom`() {
        setPosts(posts)
        open()
        scrollUp(by = 30f)

        leave()
        setPosts(posts.dropLast(1))
        open()

        assertAtNewest(POSTS - 1)
    }

    @Test
    fun `a post further up deleted meanwhile leaves the one before it at the bottom`() {
        setPosts(posts)
        open()
        scrollUp(by = 2_000f)
        val bottom =
            listState.layoutInfo.visibleItemsInfo
                .first()
                .key as Long

        leave()
        setPosts(posts.filter { it.id != bottom })
        open()

        assertEquals(0, places[bottom - 1])
    }

    @Test
    fun `a tall post edited meanwhile keeps the same part of it at the bottom`() {
        assertKeepsPart { setPosts(posts + post(POSTS + 1, TALL.lines().take(TALL_LINES * 3 / 4).joinToString("\n"))) }
    }

    @Test
    fun `a rotation meanwhile keeps the same part of a tall post at the bottom`() {
        assertKeepsPart(text = TALL_PARAGRAPH) { width = LANDSCAPE }
    }

    @Test
    fun `another font size meanwhile keeps the same part of a tall post at the bottom`() {
        assertKeepsPart { fontScale = 1.5f }
    }

    /** Half of a tall post, shown to its middle, is still below the bottom once [change] made it higher or lower. */
    private fun assertKeepsPart(
        text: String = TALL,
        change: () -> Unit,
    ) {
        setPosts(posts + post(POSTS + 1, text))
        open()
        val height = listState.entry(POSTS + 1).size
        scrollUp(by = height / 2f)

        leave()
        change()
        open()

        val post = listState.entry(POSTS + 1)
        assertTrue("The change does not change the height", post.size != height)
        assertEquals(post.size / 2f, -post.offset.toFloat(), post.size / 50f)
    }

    private fun LazyListState.entry(key: Any) = layoutInfo.visibleItemsInfo.single { it.key == key }

    @Test
    fun `scrolled past a part of a sponsored message, it opens again at the post above it`() {
        showSponsored()
        setPosts(posts)
        open()
        val card = listState.layoutInfo.visibleItemsInfo.first()
        assertTrue("A sponsored message is the last entry", card.key !is Long)
        scrollUp(by = card.size + 20f)
        val before = places

        leave()
        open()

        assertEquals(before, places)
    }

    @Test
    fun `with a sponsored message whole at the very bottom, it opens again at the newest post`() {
        showSponsored()
        setPosts(posts)
        open()

        leave()
        open()

        assertEquals(AnchorTarget.Newest, viewModel?.anchor?.target)
    }

    @Test
    fun `after process death it opens where it was`() {
        setPosts(posts)
        val handle = SavedStateHandle()
        open(handle)
        scrollUp(by = 30f)
        val before = places
        val saved = handle.keys().associateWith { handle.get<Any>(it) }

        leave()
        open(SavedStateHandle(saved))

        assertStillAt(before)
    }

    @Test
    fun `each account has its own place in the same channel`() {
        setPosts(posts)
        open()
        scrollUp(by = 30f)
        val first = places
        leave()

        activeAccount = 1
        open()
        assertAtNewest(POSTS)
        scrollUp(by = 60f)
        val second = places
        leave()

        activeAccount = 0
        open()
        assertStillAt(first)
        leave()

        activeAccount = 1
        open()
        assertStillAt(second)
    }

    private companion object {
        const val POSTS = 60L

        /** Posts that fill more than a screen. */
        const val MANY = 30
        const val TALL_LINES = 160
        val TALL = (1..TALL_LINES).joinToString("\n") { "Line $it" }
        val TALL_PARAGRAPH = (1..1_200).joinToString(" ") { "word$it" }
        val PORTRAIT = 360.dp
        val LANDSCAPE = 599.dp

        /** Enough for the list and the view model to answer each other. */
        const val ROUNDS = 5
    }
}
