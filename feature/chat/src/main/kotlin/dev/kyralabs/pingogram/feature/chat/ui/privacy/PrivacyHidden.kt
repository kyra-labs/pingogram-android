package dev.kyralabs.pingogram.feature.chat.ui.privacy

import android.content.res.Resources
import android.os.Build
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.ui.privacy.LocalPrivacyScreen
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.transcription.BubbleTranscript
import kotlin.math.max

/**
 * Whether the bubble around holds back its text and photos for the privacy screen (`REQUIREMENTS.md` FR-X25): its row
 * provides it; its text, link preview, media and every kind of content with something to hide read it. Not hidden by
 * default, as in previews and tests.
 */
internal val LocalPrivacyHidden: ProvidableCompositionLocal<Boolean> = compositionLocalOf { false }

/**
 * Whether the bubble shows what the privacy screen hides: text, a link preview, an album, or content that is
 * somebody's words or names a person, a place or a file ([isPrivate]).
 */
internal val ChatItem.Bubble.hasPrivateContent: Boolean
    get() = text.text.isNotEmpty() || linkPreview != null || album != null || content.isPrivate(transcript)

/** Whether the first tap that shows the bubble sits on its covered parts, not on all of it: [playsByItself]. */
internal val ChatItem.Bubble.revealsOnParts: Boolean
    get() = content.playsByItself

/**
 * Whether this content is played with controls that must answer the first tap while it is hidden, so that it can be
 * paused at once: a voice message and a song.
 */
private val MessageContent.playsByItself: Boolean
    get() = this is MessageContent.VoiceNote || this is MessageContent.Audio

/**
 * Whether this content, with its [transcript], is held back by the privacy screen by itself, without a caption. Every
 * kind says which it is, with no `else`: a new kind does not compile until it has decided.
 */
private fun MessageContent.isPrivate(transcript: BubbleTranscript?): Boolean =
    when (this) {
        is MessageContent.Photo,
        is MessageContent.Video,
        is MessageContent.Animation,
        is MessageContent.PaidMedia,
        is MessageContent.RichMessage,
        is MessageContent.Poll,
        is MessageContent.Checklist,
        // A person, a place, a file, a song and a picture.
        is MessageContent.Contact,
        is MessageContent.Venue,
        is MessageContent.Location,
        is MessageContent.Document,
        is MessageContent.Audio,
        is MessageContent.VideoNote,
        // Channels' and winners' names.
        is MessageContent.Giveaway,
        is MessageContent.GiveawayWinners,
        -> true

        // Nothing to hide but the words heard in it.
        is MessageContent.VoiceNote -> transcript is BubbleTranscript.Shown && transcript.text.isNotEmpty()

        // Their title, unless there is none and the app's word for the kind stands in.
        is MessageContent.Game -> title.isNotBlank()

        is MessageContent.Invoice -> title.isNotBlank()

        // Its words are the bubble's text.
        is MessageContent.Text,
        // No words, and nothing that names anybody.
        is MessageContent.Sticker,
        is MessageContent.Dice,
        is MessageContent.AnimatedEmoji,
        // The app's own words.
        is MessageContent.Story,
        is MessageContent.Expired,
        is MessageContent.Service,
        MessageContent.Unsupported,
        -> false
    }

/**
 * Whether a bubble's row hides it now ([hidden]): while the privacy screen is on (`REQUIREMENTS.md` FR-X25), until
 * [show] opens it, by a tap on the bubble ([privacyReveal], unless [tappable] is false: while messages are being
 * selected, a tap selects) or by screen readers' "Show" ([actions]), who hear [spoken] meanwhile.
 */
@Immutable
internal class PrivacyHiding(
    val hidden: Boolean,
    val tappable: Boolean,
    val onParts: Boolean = false,
    val show: () -> Unit,
) {
    /** What screen readers hear of a hidden [bubble]: its sender, never its text; null where it is not hidden. */
    fun spoken(
        resources: Resources,
        bubble: ChatItem.Bubble,
    ): String? {
        if (!hidden) return null
        return resources.getString(R.string.chat_privacy_hidden, bubble.sender.resolve(resources))
    }

    /** "Show", for screen readers, while hidden. */
    fun actions(resources: Resources): List<CustomAccessibilityAction> {
        if (!hidden) return emptyList()
        val label = resources.getString(R.string.chat_privacy_show)
        return listOf(
            CustomAccessibilityAction(label) {
                show()
                true
            },
        )
    }

    companion object {
        /** Nothing hidden: the lifted copy of a message, previews and tests. */
        val None = PrivacyHiding(hidden = false, tappable = false) {}
    }
}

/**
 * Whether [bubble]'s row hides it: shown once tapped, until the row scrolls away and leaves the composition, which
 * forgets it; never a bubble with nothing to hide ([hasPrivateContent]).
 */
@Composable
internal fun rememberPrivacyHiding(
    bubble: ChatItem.Bubble,
    selecting: Boolean,
): PrivacyHiding {
    var revealed by remember(bubble.id) { mutableStateOf(false) }
    val hidden = LocalPrivacyScreen.current && !revealed && bubble.hasPrivateContent
    val onParts = bubble.revealsOnParts
    return remember(hidden, selecting, onParts) {
        PrivacyHiding(hidden, tappable = !selecting, onParts = onParts) { revealed = true }
    }
}

/** The bubble's tap that shows it ([PrivacyHiding.show]), before anything inside takes it; none where not tappable. */
internal fun Modifier.privacyReveal(privacy: PrivacyHiding): Modifier =
    if (privacy.hidden && privacy.tappable && !privacy.onParts) revealOnTap(privacy.show) else this

/**
 * The tap that shows a bubble whose covered parts take it ([PrivacyHiding.onParts]), which each cover reads
 * ([currentPrivacyCover]); null for every other bubble, whose row takes the tap ([privacyReveal]).
 */
internal val LocalPrivacyPartReveal: ProvidableCompositionLocal<(() -> Unit)?> = compositionLocalOf { null }

/** [PrivacyHiding.show] for the covered parts of a hidden, tappable bubble that reveals on its parts; else null. */
internal fun PrivacyHiding.partReveal(): (() -> Unit)? = show.takeIf { hidden && tappable && onParts }

/**
 * How the privacy screen covers a bubble's text: blurred by [radius] (API 31+), else filled with [color], cut to
 * [shape], or to [lineShape] where the cover is as low as one line of text, which [shape] would make a pill.
 */
@Immutable
internal class PrivacyCover(
    val radius: Dp,
    val color: Color,
    val shape: Shape,
    val lineShape: Shape = shape,
    val onReveal: (() -> Unit)? = null,
) {
    /** The shape for a cover of [size]: [lineShape] where [shape]'s corners would take most of its height. */
    fun shapeFor(
        size: Size,
        density: Density,
    ): Shape {
        val corner = (shape as? CornerBasedShape)?.topStart?.toPx(size, density) ?: return shape
        return if (corner * PILL_HEIGHTS > size.height) lineShape else shape
    }

    private companion object {
        /** A cover lower than this many corner radii reads as a pill. */
        const val PILL_HEIGHTS = 4
    }
}

/**
 * The bubble's [PrivacyCover] while [hidden] ([LocalPrivacyHidden]), from the theme, for text as large as [largest],
 * the largest style under it ([privacyBlurRadius]), cut to [shape], the covered thing's own; without one, to the
 * theme's small shape, as text gets, and to its extra small shape where the text is one line; null while it shows.
 */
@Composable
internal fun currentPrivacyCover(
    largest: TextStyle,
    shape: Shape? = null,
    hidden: Boolean = LocalPrivacyHidden.current,
): PrivacyCover? =
    if (hidden) {
        val radius =
            privacyBlurRadius(
                base = MaterialTheme.sizes.privacyScreenBlur,
                text = largest.fontSize,
                reference = MaterialTheme.typography.bodyLarge.fontSize,
                density = LocalDensity.current,
            )
        PrivacyCover(
            radius = radius,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shape = shape ?: MaterialTheme.shapes.small,
            lineShape = shape ?: MaterialTheme.shapes.extraSmall,
            onReveal = LocalPrivacyPartReveal.current,
        )
    } else {
        null
    }

/**
 * The blur that makes [text] unreadable: [base] for `bodyLarge` at its default size ([reference], at font scale 1),
 * growing in proportion with the size [text] is drawn at, after the system's font scale and the app's text size;
 * never less than [base].
 */
internal fun privacyBlurRadius(
    base: Dp,
    text: TextUnit,
    reference: TextUnit,
    density: Density,
): Dp {
    if (!text.isSp || !reference.isSp) return base
    val drawn = with(density) { text.toDp() }
    return base * max(1f, drawn.value / reference.value)
}

/**
 * What the bubble's text, link preview and quoted words draw under [cover]: blurred on API 31+ (a `RenderEffect`, in
 * the draw phase), a `surfaceContainerHighest` fill below, which draws nothing of them; both cut to the cover's shape,
 * so no straight edge shows inside a round bubble; a tap on it shows the bubble where its parts take that tap
 * ([LocalPrivacyPartReveal]). Media hide as spoilers do
 * instead, behind their blurred minithumbnail: no blur on media (`docs/PERFORMANCE.md`). Nothing while [cover] is null.
 */
internal fun Modifier.privacyCover(cover: PrivacyCover?): Modifier {
    if (cover == null) return this
    // Where the bubble's parts take the tap that shows it, this one does.
    val tapped = cover.onReveal?.let { revealOnTap(it) } ?: this
    return tapped.covered(cover)
}

private fun Modifier.covered(cover: PrivacyCover): Modifier =
    when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            graphicsLayer {
                renderEffect = BlurEffect(cover.radius.toPx(), cover.radius.toPx(), TileMode.Decal)
                shape = cover.shapeFor(size, this)
                clip = true
            }
        }

        else -> {
            drawWithContent {
                drawOutline(cover.shapeFor(size, this).createOutline(size, layoutDirection, this), cover.color)
            }
        }
    }

/**
 * Calls [onReveal] on a tap, before anything inside sees it: a link, a mention or a photo under the tap is not opened
 * by it. A long press or a drag passes through untouched, to open the message's actions or scroll the list.
 */
internal fun Modifier.revealOnTap(onReveal: () -> Unit): Modifier =
    pointerInput(onReveal) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val tap = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { awaitTapUp(down) }
            if (tap != null) {
                tap.consume()
                onReveal()
            }
        }
    }

/** The release of [down] where it stays within the touch slop; null where it moves away or is lost. */
private suspend fun AwaitPointerEventScope.awaitTapUp(down: PointerInputChange): PointerInputChange? {
    var change: PointerInputChange? = down
    while (change != null && change.pressed) {
        change =
            awaitPointerEvent(PointerEventPass.Initial)
                .changes
                .firstOrNull { it.id == down.id }
                ?.takeIf { (it.position - down.position).getDistance() <= viewConfiguration.touchSlop }
    }
    return change
}
