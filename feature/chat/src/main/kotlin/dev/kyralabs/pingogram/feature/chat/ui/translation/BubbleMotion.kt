package dev.kyralabs.pingogram.feature.chat.ui.translation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import dev.kyralabs.pingogram.core.ui.transition.isReducedMotion
import dev.kyralabs.pingogram.core.ui.transition.snapWhenReducedMotion
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.TextLayoutHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Where a bubble's layout puts what moves as its text changes, in px from its top start: its own size, the top of its
 * link preview, and the end and width of its meta; [NONE] for a piece it does not have. The meta, and the label in it,
 * are as far above [metaBottom] and [labelBottom] as they are above the bubble's bottom at rest.
 */
internal data class BubbleFrame(
    val width: Int,
    val height: Int,
    val previewTop: Int = NONE,
    val metaEnd: Int = NONE,
    val metaWidth: Int = NONE,
    val metaBottom: Int = height,
    val labelBottom: Int = height,
) {
    companion object {
        const val NONE = -1
    }
}

/** Something a bubble shows, fading in ([alpha] towards 1) or, once another took its place, out. */
internal class Fading<T>(
    val value: T,
    alpha: Float = 1f,
) {
    val alpha = Animatable(alpha)
}

/** A text of a bubble, as [bubble] has it, with its own layout. [id] keeps its node while others come and go. */
@Stable
internal class ShownText(
    val id: Int,
    bubble: ChatItem.Bubble,
) {
    var bubble by mutableStateOf(bubble)
    val layout = TextLayoutHolder()

    /** Media without a caption has none. */
    val hasText: Boolean
        get() =
            bubble.text.text
                .isNotEmpty()
}

/**
 * What a bubble shows, to tell its translation or summary changing while it is on screen from one it shows as it is: a
 * bubble that scrolls into view or opens translated composes no animation, only this.
 *
 * @property motion the change under way; null at rest.
 */
@Stable
internal class ShownBubble(
    private var bubble: ChatItem.Bubble,
) {
    var motion by mutableStateOf<BubbleMotion?>(null)
        private set

    private var text = ShownText(id = 0, bubble)

    /** Its texts: at rest the one it shows; in a change those that fade out first, and the one it shows last. */
    val texts: List<ShownText> get() = motion?.texts?.map { it.value } ?: listOf(text)

    /** Its entry's key in the list. */
    val key: Any get() = bubble.key

    /** The layout of the text it shows, for its measure policy. */
    val textLayout: TextLayoutHolder get() = text.layout

    /** How it was laid out last. */
    var frame: BubbleFrame? = null
        private set

    /** Whether a message below joins its group in [next], which so no longer shows its time. */
    fun losesTimeIn(next: ChatItem.Bubble): Boolean =
        next.translation == bubble.translation &&
            bubble.showsTime &&
            !next.showsTime &&
            next.position.joinsNext &&
            !bubble.position.joinsNext

    /**
     * Shows [next], in motion where a translation or summary came, went or changed and it is [onScreen], or where only
     * its time goes ([losesTime]).
     */
    fun show(
        next: ChatItem.Bubble,
        losesTime: Boolean = false,
        onScreen: () -> Boolean,
    ) {
        val previous = bubble
        if (next === previous) return
        bubble = next
        val changes = next.translation != previous.translation
        // Not observed: this composition is the one that starts the change, and what it holds is read further down.
        Snapshot.withoutReadObservation {
            val starts = frame != null && (losesTime || (changes && onScreen()))
            // A text that changes has the entries around it follow, which a time that goes does not: it takes over.
            val running =
                motion?.takeUnless { changes && it.isTimeOnly }
                    ?: if (starts) BubbleMotion(text, previous, isTimeOnly = losesTime) else null
            if (running == null) text.bubble = next else text = running.show(next)
            motion = running
        }
    }

    /** The [natural] frame at rest, the one on the way to it in a change. Called as the bubble measures. */
    fun layOut(natural: BubbleFrame): BubbleFrame {
        val shown = motion?.towards(natural, from = frame ?: natural) ?: natural
        frame = shown
        return shown
    }

    /** How wide it is laid out in a change, before its layout says where that leads; null at rest. */
    fun widthOnTheWay(): Int? = motion?.let { it.frame ?: frame }?.width

    /** By how much its next layout is taller than its last one, in a change. */
    fun heightChange(): Int {
        val next = motion?.frame ?: return 0
        return next.height - (frame?.height ?: next.height)
    }

    /** By how much its next layout is shorter, on its way to a shorter one: not as the spring swings past a height. */
    fun shortening(): Int {
        val goal = motion?.shorterHeight ?: return 0
        val last = frame?.height ?: goal
        return max(last, goal) - max(last + heightChange(), goal)
    }

    /** The change is over: only the text it shows is left. */
    fun settle() {
        motion = null
    }
}

/**
 * A bubble's change from one text to another (`docs/DESIGN_SYSTEM.md` §6 "Message translation"), read in the layout and
 * draw phases only: its [frame] moves on the spatial spring from where it was, and the texts and labels fade over one
 * another. Each text is laid out once, at its own size. Changing again on the way turns back from where everything is.
 *
 * @property isTimeOnly a message below joined the bubble's group, and only its time goes: the bubble gets narrower and
 *   its lower corner smaller ([corner]), while its height is the new one at once, so nothing around it has to follow.
 */
@Stable
internal class BubbleMotion(
    text: ShownText,
    bubble: ChatItem.Bubble,
    val isTimeOnly: Boolean = false,
) {
    /** The texts, the one shown last. */
    var texts by mutableStateOf(listOf(Fading(text)))
        private set

    /** The translation labels of the meta, the one shown last: null where it has none. */
    var labels by mutableStateOf(listOf(Fading(bubble.translation)))
        private set

    /** The whole meta, for a bubble that shows its time with its translation only. */
    val meta = Animatable(if (bubble.showsTime) 1f else 0f)

    /** How far the corner beside the message that joined is on its way to its new size. */
    val corner = Animatable(if (isTimeOnly) 0f else 1f)

    /** The bubble whose meta is shown, or fades out. */
    var metaOf by mutableStateOf(bubble)
        private set

    private var showsTime by mutableStateOf(bubble.showsTime)

    /** The time comes or goes with the label, so the meta moves as a whole. */
    private var isMetaWhole = !bubble.showsTime

    /** How wide the meta is without a label: what stays of it as one comes or goes. */
    private var timeWidth = 0

    private val startsWithLabel = bubble.translation != null
    private var nextTextId = text.id + 1

    private var target by mutableStateOf<BubbleFrame?>(null)

    /** The bubble's frame at rest, and whether it has a label, that [target] was worked out for. */
    private var aim: Pair<BubbleFrame, Boolean>? = null
    private var track: FrameTrack? = null

    /** The height it is on its way to, where that is less than the one it came from. */
    var shorterHeight: Int? = null
        private set

    /** Where the bubble is on its way; null until its layout says where that leads. */
    val frame: BubbleFrame?
        get() {
            val goal = target ?: return null
            val now = track?.frame(isMetaWhole)
            return if (isTimeOnly) now?.copy(height = goal.height) else now
        }

    /** How far the label shown still is from its place, towards the meta's end. */
    val labelOffset: Int get() = (target?.metaWidth ?: 0) - (frame?.metaWidth ?: 0)

    /** How wide the label shown last is, without its symbol, which its layout sets ([fadingLabel]); 0 before that. */
    var labelWidth by mutableIntStateOf(0)

    /** How much of a label shows before the time beside it starts, as the room for it grows or shrinks. */
    val labelRoom: Int get() = if (labelWidth == 0) Int.MAX_VALUE else labelWidth - labelOffset

    /**
     * How much of the meta, from its end, slides over the texts, which keep clear of it: all of it as one label turns
     * into another, else the time. A label that comes or goes fades in its place, clear of its text.
     */
    val slidingWidth: Int
        get() =
            when {
                labels.size > 1 && labels.last().value != null -> frame?.metaWidth ?: 0
                isMetaWhole -> 0
                else -> timeWidth
            }

    /** Whether [text] keeps clear of the meta that slides over it: not the one that comes as the meta goes. */
    fun keepsClear(text: Fading<*>): Boolean = showsTime || text !== texts.last()

    /** What the texts show through, which the bubble's layout sets with its [frame]; null until then. */
    var window by mutableStateOf<TextWindow?>(null)

    /** Takes [next] up in composition and returns its text: the one fading out if it is that again. */
    fun show(next: ChatItem.Bubble): ShownText {
        val before = texts.last().value
        if (next.text == before.bubble.text) {
            before.bubble = next
        } else {
            val back = texts.find { it.value.bubble.text == next.text }?.also { it.value.bubble = next }
            texts = texts.endingWith(back ?: Fading(ShownText(nextTextId++, next), alpha = 0f))
        }
        if (next.showsTime) {
            // A meta that comes as a whole brings its label with it.
            val label = labels.find { it.value == next.translation }
            labels =
                if (meta.value > 0f) {
                    labels.endingWith(label ?: Fading(next.translation, alpha = 0f))
                } else {
                    listOf(Fading(next.translation))
                }
            metaOf = next
        }
        showsTime = next.showsTime
        isMetaWhole = isMetaWhole || !next.showsTime
        return texts.last().value
    }

    private fun <T> List<Fading<T>>.endingWith(shown: Fading<T>) = filter { it !== shown && it.value != null } + shown

    /** The frame to lay the bubble out with now, which is on its way to [natural]; [from] is where it was at rest. */
    fun towards(
        natural: BubbleFrame,
        from: BubbleFrame,
    ): BubbleFrame {
        val start = frame ?: from
        if (track == null) {
            track = FrameTrack(start.withPiecesOf(natural, startsWithLabel))
            if (!startsWithLabel) timeWidth = start.metaWidth
        }
        val hasLabel = showsTime && labels.last().value != null
        // Only where it leads somewhere else: worked out again on the way, its rounding would start the springs anew.
        if (aim != natural to hasLabel) {
            aim = natural to hasLabel
            shorterHeight = natural.height.takeIf { it < start.height }
            if (!hasLabel) timeWidth = natural.metaWidth
            // A label that goes keeps sliding to where it was going.
            target = natural.withPiecesOf(start.copy(metaWidth = target?.metaWidth ?: start.metaWidth), hasLabel)
        }
        return frame ?: from
    }

    /**
     * This frame with the pieces it lacks where [other] has them: one that comes or goes fades in its place, and the
     * bubble's edge uncovers or covers it. So does a label ([hasLabel]), beside the time where that stays.
     */
    private fun BubbleFrame.withPiecesOf(
        other: BubbleFrame,
        hasLabel: Boolean,
    ): BubbleFrame {
        fun missing(piece: Int) = piece == BubbleFrame.NONE
        return copy(
            previewTop = if (missing(previewTop)) other.previewTop else previewTop,
            metaEnd = if (missing(metaEnd)) other.metaEnd else metaEnd,
            metaWidth = if (missing(metaWidth) || !hasLabel) other.metaWidth else metaWidth,
            labelBottom = if (hasLabel) labelBottom else other.labelBottom,
        )
    }

    /** Runs the change to its end, whatever is asked on the way; [onHeight] gets each step's change of the height. */
    suspend fun run(
        specs: BubbleMotionSpecs,
        onHeight: (Int) -> Unit,
    ) = coroutineScope {
        launch { snapshotFlow { target }.filterNotNull().collect { moveTo(it, specs, onHeight) } }
        launch { snapshotFlow { Triple(texts, labels, showsTime) }.collect { fade(specs) } }
        if (isTimeOnly) launch { corner.animateTo(1f, specs.spatial) }
        do {
            snapshotFlow { isSettled() }.first { it }
            // The last step is laid out before anything else changes.
            withFrameNanos { }
        } while (!isSettled())
        coroutineContext.job.cancelChildren()
    }

    private fun CoroutineScope.moveTo(
        goal: BubbleFrame,
        specs: BubbleMotionSpecs,
        onHeight: (Int) -> Unit,
    ) {
        val track = track ?: return
        track.towards(goal).forEach { (value, end) ->
            // Launched beside the one it replaces, which hands its speed over.
            launch {
                var last = value.pixels
                value.animateTo(end.toFloat(), specs.spatial) {
                    val now = pixels
                    if (value === track.height && now != last) onHeight(now - last)
                    last = now
                }
            }
        }
    }

    private fun CoroutineScope.fade(specs: BubbleMotionSpecs) {
        fun Animatable<Float, *>.fadeTo(alpha: Float) =
            launch { animateTo(alpha, if (alpha == 1f) specs.fadeIn else specs.fadeOut) }
        (texts + labels).forEach { it.alpha.fadeTo(if (it.isShown()) 1f else 0f) }
        meta.fadeTo(if (showsTime) 1f else 0f)
    }

    private fun Fading<*>.isShown() = this === texts.last() || this === labels.last()

    private fun isSettled(): Boolean {
        val goal = target ?: return false
        return track?.isAt(goal) == true &&
            (texts + labels).all { it.alpha.value == if (it.isShown()) 1f else 0f } &&
            meta.value == (if (showsTime) 1f else 0f) &&
            corner.value == 1f
    }
}

/** A bubble's frame on its way from [start], each of its values on a spring of its own. */
private class FrameTrack(
    start: BubbleFrame,
) {
    private val width = Animatable(start.width.toFloat())
    val height = Animatable(start.height.toFloat())
    private val previewTop = Animatable(start.previewTop.toFloat())
    private val metaEnd = Animatable(start.metaEnd.toFloat())
    private val metaWidth = Animatable(start.metaWidth.toFloat())
    private val labelBottom = Animatable(start.labelBottom.toFloat())

    /** Where the bubble is now, its meta with the label ([isMetaWhole]) or with the bubble's bottom. */
    fun frame(isMetaWhole: Boolean): BubbleFrame {
        val bottom = height.pixels
        val labelBottom = labelBottom.pixels
        return BubbleFrame(
            width = width.pixels,
            height = bottom,
            previewTop = previewTop.value.roundToInt(),
            metaEnd = metaEnd.value.roundToInt(),
            metaWidth = metaWidth.value.roundToInt(),
            metaBottom = if (isMetaWhole) labelBottom else bottom,
            labelBottom = labelBottom,
        )
    }

    /** Each of its values with where [goal] has it. */
    fun towards(goal: BubbleFrame) =
        listOf(
            width to goal.width,
            height to goal.height,
            previewTop to goal.previewTop,
            metaEnd to goal.metaEnd,
            metaWidth to goal.metaWidth,
            labelBottom to goal.labelBottom,
        )

    fun isAt(goal: BubbleFrame) = towards(goal).all { (value, end) -> value.value == end.toFloat() }
}

/**
 * The whole pixels a layout takes, 0 at the least: as a very tall bubble becomes a short one, its spring swings past
 * the short height, and past 0.
 */
private val Animatable<Float, *>.pixels: Int get() = value.roundToInt().coerceAtLeast(0)

/** The motion scheme's springs a change runs on; snaps with reduced motion. */
internal class BubbleMotionSpecs(
    val spatial: FiniteAnimationSpec<Float>,
    val fadeIn: FiniteAnimationSpec<Float>,
    val fadeOut: FiniteAnimationSpec<Float>,
)

/**
 * What [bubble] shows ([ShownBubble]), in motion where its translation or summary changes while [changes] has it on
 * screen, and where a new message below it joins its group; without [changes] (a list or a copy that does not move its
 * bubbles) every change shows at once.
 */
@Composable
internal fun rememberShownBubble(
    bubble: ChatItem.Bubble,
    changes: BubbleChanges?,
): ShownBubble {
    // By key: a message gets another id as it is sent, and an album as more of it loads.
    val shown = remember(bubble.key) { ShownBubble(bubble) }
    val losesTime = shown.losesTimeIn(bubble) && changes?.restAt(bubble.key) == true && !isReducedMotion()
    shown.show(bubble, losesTime, onScreen = { changes?.isOnScreen(bubble.key) == true })
    val motion = shown.motion
    if (motion != null && changes != null) {
        val scheme = MaterialTheme.motionScheme
        val specs =
            BubbleMotionSpecs(
                spatial = snapWhenReducedMotion(scheme.defaultSpatialSpec()),
                fadeIn = snapWhenReducedMotion(scheme.defaultEffectsSpec()),
                fadeOut = snapWhenReducedMotion(scheme.fastEffectsSpec()),
            )
        LaunchedEffect(motion) {
            if (motion.isTimeOnly) {
                motion.run(specs, onHeight = {})
            } else {
                changes.during(shown) { motion.run(specs, changes::follow) }
            }
            shown.settle()
        }
    }
    return shown
}
