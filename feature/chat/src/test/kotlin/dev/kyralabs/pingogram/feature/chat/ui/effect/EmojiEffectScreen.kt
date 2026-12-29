package dev.kyralabs.pingogram.feature.chat.ui.effect

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.DoubleTapAction
import dev.kyralabs.pingogram.core.domain.model.EmojiEffectTap
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.Sticker
import dev.kyralabs.pingogram.core.domain.model.StickerFormat
import dev.kyralabs.pingogram.core.testing.FakeEmojiEffectRepository
import dev.kyralabs.pingogram.core.testing.FakeTypingStatusRepository
import dev.kyralabs.pingogram.core.ui.sticker.AnimatedStickers
import dev.kyralabs.pingogram.core.ui.sticker.LocalAnimatedStickers
import dev.kyralabs.pingogram.core.ui.sticker.StickerAnimation
import dev.kyralabs.pingogram.core.ui.sticker.StickerFrameRenderer
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused
import dev.kyralabs.pingogram.feature.chat.ui.ChatContent
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ChatScreen
import dev.kyralabs.pingogram.feature.chat.ui.ChatUiState
import dev.kyralabs.pingogram.feature.chat.ui.DoubleTapReaction
import dev.kyralabs.pingogram.feature.chat.ui.FakeChatActionRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeChatRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeFileRepository
import dev.kyralabs.pingogram.feature.chat.ui.GroupPosition
import dev.kyralabs.pingogram.feature.chat.ui.LocalDoubleTapReaction
import dev.kyralabs.pingogram.feature.chat.ui.ReactionLabel
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertTrue
import java.io.File
import kotlin.time.AbstractLongTimeSource
import kotlin.time.DurationUnit

/**
 * A private chat's screen with big emoji, whose effects come from [effects] and whose taps on other things are
 * [events]. The test moves its clock and draws it ([drawUntil]), as Robolectric draws only for a picture. Its stickers
 * play for half a second, each frame drawn by [artwork] from its share of the whole; one color each unless given.
 */
internal class EmojiEffectScreen(
    private val rule: AndroidComposeTestRule<*, ComponentActivity>,
    private val variant: ScreenshotVariant = ScreenshotVariant.Light,
    private val artwork: (isEffect: Boolean, progress: Float, bitmap: Bitmap) -> Unit = { isEffect, _, bitmap ->
        bitmap.eraseColor((if (isEffect) Color.Red else Color.Yellow).toArgb())
    },
) {
    val effects = FakeEmojiEffectRepository()
    val actions = FakeChatActionRepository()
    val typingStatus = FakeTypingStatusRepository()
    val events = mutableListOf<ChatEvent>()
    val haptics = mutableListOf<HapticFeedbackType>()
    val still = MutableStateFlow(false)

    /** Whether something covers the chat, as a menu or the media viewer does. */
    var covered by mutableStateOf(false)
    var shows by mutableStateOf(true)
    var state by mutableStateOf(chatOf(emoji(NEWEST)))

    private val frames = mutableMapOf<String, Int>()
    private val files = FakeFileRepository()
    private val chats = FakeChatRepository()

    private val clock =
        object : AbstractLongTimeSource(DurationUnit.MILLISECONDS) {
            override fun read() = rule.mainClock.currentTime
        }

    private val haptic =
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                haptics += hapticFeedbackType
            }
        }

    /** How many effects are laid out over the chat. */
    val playing: Int get() = rule.onAllNodesWithTag(EMOJI_EFFECT_TEST_TAG).fetchSemanticsNodes().size

    /** The reactions and replies that double taps asked for. */
    val doubleTaps: List<ChatEvent> get() = events.filter { it is ChatEvent.ToggleReaction || it is ChatEvent.Reply }

    /** How many times a message's actions were asked for. */
    val menus: Int get() = events.count { it is ChatEvent.ShowMessageActions }

    /** Shows the chat, of [type], where stickers [loop] in [places] places. */
    fun show(
        type: ChatType = ChatType.Private(CHAT),
        loop: Boolean = true,
        places: Int = AnimatedStickers.MAX_ANIMATING,
    ) {
        for (id in listOf(NEWEST, NEWEST + 1)) {
            files.setFile(id.toInt(), FileState.Downloaded("$id.tgs", size = 100))
        }
        setEffectFile(DOWNLOADED)
        chats.setChats(ChatFixtures.chat(CHAT, type))
        val viewModel = EmojiEffectViewModel(CHAT, effects, chats, actions, typingStatus)
        val stickers =
            AnimatedStickers(
                files = files,
                decoder = ::animation,
                renderDispatcher = Dispatchers.Unconfined,
                maxAnimating = places,
                still = still,
                loop = MutableStateFlow(loop),
                timeSource = clock,
            )
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(
                LocalAnimatedStickers provides stickers,
                LocalEmojiEffectViewModel provides viewModel,
                LocalHapticFeedback provides haptic,
                LocalAnimationsPaused provides { covered },
                LocalDoubleTapReaction provides
                    DoubleTapReaction(ReactionLabel.Emoji("❤"), DoubleTapAction.React, DoubleTapAction.Reply),
            ) {
                ScreenshotTheme(variant) {
                    Box(Modifier.fillMaxSize()) {
                        if (shows) ChatScreen(state = state, onEvent = { events += it }, onBack = {})
                    }
                }
            }
        }
        draw(SETTLE_FRAMES)
    }

    /** The row of message [id]. */
    fun row(id: Long): SemanticsNodeInteraction = rule.onNodeWithContentDescription("${nameOf(id)}, ", substring = true)

    /** Taps message [id]'s emoji, which is at the row's start, [times] times in quick succession. */
    fun tap(
        id: Long,
        times: Int = 1,
    ) = tapAt(id, EMOJI_CENTER, times)

    /** Taps the empty space of message [id]'s row beside its emoji, [times] times in quick succession. */
    fun tapBeside(
        id: Long,
        times: Int = 1,
    ) = tapAt(id, BESIDE_EMOJI, times)

    private fun tapAt(
        id: Long,
        fromStart: Dp,
        times: Int,
    ) {
        row(id).performTouchInput {
            val start = fromStart.toPx()
            val x = if (variant.layoutDirection == LayoutDirection.Rtl) width - start else start
            repeat(times) {
                if (it > 0) advanceEventTime(BETWEEN_TAPS_MILLIS)
                click(Offset(x, centerY))
            }
        }
    }

    /** The other person taps message [id]'s emoji. */
    fun tapByOther(
        id: Long,
        chatId: Long = CHAT,
    ) = effects.tapByOther(EmojiEffectTap(chatId, id, EFFECT))

    /** The effect's file, there at first, is [state] now. */
    fun setEffectFile(state: FileState) = files.setFile(EFFECT_FILE, state)

    fun draw(frames: Int) =
        repeat(frames) {
            rule.mainClock.advanceTimeByFrame()
            rule.onRoot().captureToImage()
        }

    fun drawUntil(condition: () -> Boolean) {
        repeat(MAX_FRAMES) {
            if (condition()) return
            draw(1)
        }
        assertTrue("Not in time", condition())
    }

    /** How many frames of message [id]'s emoji were drawn. */
    fun framesOf(id: Long): Int = frames["$id.tgs"] ?: 0

    private fun animation(file: File): StickerAnimation =
        object : StickerAnimation {
            override val frameCount = FRAMES
            override val frameRate = 30f
            override val byteCount = 1

            override fun newRenderer() =
                StickerFrameRenderer { frame: Int, bitmap: Bitmap ->
                    frames[file.name] = (frames[file.name] ?: 0) + 1
                    artwork(file.name == DOWNLOADED.path, frame / (FRAMES - 1f), bitmap)
                    true
                }
        }

    companion object {
        const val CHAT = ChatPreviewData.ADA
        const val NEWEST = 100L
        private const val EFFECT_FILE = 2
        private const val FRAMES = 15
        private const val SETTLE_FRAMES = 20
        private const val MAX_FRAMES = 80
        private const val BETWEEN_TAPS_MILLIS = 100L
        private val EMOJI_CENTER = 60.dp
        private val BESIDE_EMOJI = 150.dp

        val EFFECT = sticker(EFFECT_FILE)

        val DOWNLOADED = FileState.Downloaded("effect.tgs", size = 100)

        /** The answer to a tap on an emoji with effects. */
        val WITH_EFFECT = Outcome.Success(EFFECT)

        /** The answer where TDLib has none: its 404. */
        val NONE = Outcome.Success(null)

        fun nameOf(id: Long) = "Sender $id"

        /** The conversation of [items], the newest first. */
        fun chatOf(vararg items: ChatItem) =
            ChatUiState(
                header = ChatPreviewData.privateChat.header,
                content =
                    ChatContent.Content(
                        items.toList().toImmutableList(),
                        reachedStart = true,
                        isLoadingOlder = false,
                        null,
                    ),
            )

        /** Message [id], incoming: one big [emoji]. */
        fun emoji(
            id: Long,
            emoji: String = "🎉",
        ): ChatItem.Bubble = bubble(id, MessageContent.AnimatedEmoji(emoji, sticker(id.toInt())), text = "")

        /** Message [id], incoming, a line of text. */
        fun text(id: Long): ChatItem.Bubble =
            bubble(id, MessageContent.Text(FormattedText("Hi", persistentListOf()), linkPreview = null), text = "Hi")

        private fun bubble(
            id: Long,
            content: MessageContent,
            text: String,
        ) = ChatItem.Bubble(
            id = id,
            isOutgoing = false,
            position = GroupPosition.Single,
            sender = UiText.Plain(nameOf(id)),
            senderId = CHAT,
            showsSenderName = false,
            avatar = null,
            hasAvatarColumn = false,
            time = "9:41 AM",
            isEdited = false,
            status = null,
            forwardedFrom = null,
            reply = null,
            content = content,
            contentLabel = null,
            text = FormattedText(text, persistentListOf()),
            spoilersRevealed = false,
            linkPreview = null,
            reactions = persistentListOf(),
            date = UiText.Plain("Today"),
        )

        private fun sticker(fileId: Int) =
            Sticker(
                setId = 0,
                width = 512,
                height = 512,
                emoji = "",
                format = StickerFormat.Tgs,
                thumbnail = null,
                file = FileRef(fileId, size = 100),
            )
    }
}
