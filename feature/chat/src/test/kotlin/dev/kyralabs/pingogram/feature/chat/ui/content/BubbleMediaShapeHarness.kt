package dev.kyralabs.pingogram.feature.chat.ui.content

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.MessageAlbum
import dev.kyralabs.pingogram.feature.chat.ui.MessageBubbleRow
import dev.kyralabs.pingogram.feature.chat.ui.MessageJumpState
import dev.kyralabs.pingogram.feature.chat.ui.MessageShortcuts
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.rememberBubbleResources
import org.junit.rules.TestRule
import kotlin.math.abs
import kotlin.math.roundToInt

/** A window wide and tall enough for every conversation width tried, at the reporter's density (3x). */
internal const val SHAPE_WINDOW = "w900dp-h1400dp-xxhdpi"

private const val DENSITY = 3

internal fun Int.asPx() = this * DENSITY

/** The media's widest (`sizes.mediaMaxWidth`), tallest (`mediaMaxHeight`) and shortest (`mediaMinSize`). */
internal val MEDIA_MAX_WIDTH = 320.asPx()
private val MEDIA_MAX_HEIGHT = 360.asPx()
private val MEDIA_MIN_SIZE = 120.asPx()

/** The size a medium of [mediaWidth] x [mediaHeight] should have once laid out [width] pixels wide. */
internal fun shapeAt(
    width: Int,
    mediaWidth: Int,
    mediaHeight: Int,
): IntSize {
    val height = (width.toDouble() * mediaHeight / mediaWidth).roundToInt()
    return IntSize(width, height.coerceIn(MEDIA_MIN_SIZE, MEDIA_MAX_HEIGHT))
}

/**
 * The media width in a conversation [conversation] dp wide: the list pads its rows by 12 dp a side, a bubble takes
 * at most 80% of a row, and media at most 320 dp.
 */
internal fun bubbleMediaWidth(conversation: Int): Int =
    minOf(((conversation - 2 * 12).asPx() * 0.8f).toInt(), MEDIA_MAX_WIDTH)

/** Fails unless [actual] is [expected], to within a pixel of rounding in height. */
internal fun assertShape(
    expected: IntSize,
    actual: IntSize,
) {
    if (actual.width != expected.width || abs(actual.height - expected.height) > 1) {
        throw AssertionError(
            "expected ${expected.width}x${expected.height} px, was ${actual.width}x${actual.height} px",
        )
    }
}

/** Shows [bubble] as the list's row does, in a conversation [conversation] wide. */
internal fun <A : ComponentActivity> AndroidComposeTestRule<out TestRule, A>.showRow(
    bubble: ChatItem.Bubble,
    conversation: Dp,
    direction: LayoutDirection = LayoutDirection.Ltr,
) {
    setContent {
        PingogramTheme(dynamicColor = false) {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                val jump = remember { MessageJumpState() }
                val resources = rememberBubbleResources(jump, MessageShortcuts())
                Box(Modifier.width(conversation).padding(horizontal = MaterialTheme.spacing.medium)) {
                    MessageBubbleRow(bubble, fileState = null, Playback.Stopped, resources, onEvent = {})
                }
            }
        }
    }
    waitForIdle()
}

/** The laid-out sizes of what a tap opens with the label [label]: the row's media, one per album cell. */
internal fun <A : ComponentActivity> AndroidComposeTestRule<out TestRule, A>.mediaSizes(label: Int): List<IntSize> {
    val text = activity.getString(label)
    val opens = SemanticsMatcher("opens with '$text'") { it.config.getOrNull(SemanticsActions.OnClick)?.label == text }
    return onAllNodes(opens, useUnmergedTree = true).fetchSemanticsNodes().map { it.size }
}

/** A message of [content], with [caption] under it (none when empty). */
internal fun shapeBubble(
    content: MessageContent,
    caption: String = "",
    isOutgoing: Boolean = false,
    album: MessageAlbum? = null,
): ChatItem.Bubble =
    ChatPreviewData.bubble(
        id = 26,
        text = caption,
        time = "8:45 PM",
        isOutgoing = isOutgoing,
        content = content,
        album = album,
    )

internal val SQUARE = MediaShape("square", 500, 500)
internal val WIDESCREEN = MediaShape("16:9", 1280, 720)
