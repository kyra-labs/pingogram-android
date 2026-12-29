package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainWidth
import dev.kyralabs.pingogram.core.ui.theme.popIn
import dev.kyralabs.pingogram.core.ui.theme.popOut
import kotlin.math.roundToInt

/**
 * An unread count as [text] says it, [unreadCountText] unless told (`docs/DESIGN_SYSTEM.md` §5, audit MM-04 and
 * MM-07): a new count rolls in on the motion scheme's fast spatial spring, up from below when it grows and down from
 * above when it shrinks, the old one rolling out the other way, each fading on the fast effects spring, clipped to the
 * badge, whose width moves with the digits on the same spring ([asWideAs]). At rest it is the text alone
 * ([AnimatedOnChange]). Each text is laid out once, also while the width moves.
 */
@Composable
internal fun RollingCount(
    count: Int,
    text: @Composable (Int) -> String = { unreadCountText(it) },
) {
    AnimatedOnChange(
        target = count,
        animated = { transition ->
            val motion = MaterialTheme.motionScheme
            val counts = remember { mutableStateListOf<CountWidth>() }
            transition.AnimatedContent(
                modifier = Modifier.clipToBounds().asWideAs(counts),
                transitionSpec = {
                    val sign = if (targetState > initialState) 1 else -1
                    val enter =
                        slideInVertically(motion.fastSpatialSpec()) { it * sign } +
                            fadeIn(motion.fastEffectsSpec())
                    val exit =
                        slideOutVertically(motion.fastSpatialSpec()) { -it * sign } +
                            fadeOut(motion.fastEffectsSpec())
                    enter togetherWith exit using null
                },
            ) {
                val part =
                    this.transition.animateFloat({ motion.fastSpatialSpec() }, label = "countWidth") { state ->
                        if (state == EnterExitState.Visible) 1f else 0f
                    }
                val width = remember(part) { CountWidth(part) }
                DisposableEffect(width) {
                    counts += width
                    onDispose { counts -= width }
                }
                CountText(text(it), Modifier.measuredFor(width))
            }
        },
    ) { CountText(text(it)) }
}

// Compose's own size animations (`expandHorizontally`, `SizeTransform`, `animateContentSize`) tell a parent that asks
// for the intrinsic width the one at their end. Material's `ButtonGroup`, the folder tabs' row, gives its buttons their
// intrinsic widths, so a tab would jump to that width at once. These two say the width they have in this frame.

/**
 * How wide a count that rolls in or out is by itself, [whole], and the [part] of that it adds to the badge: from 0 to 1
 * as it comes, back to 0 as it goes. All counts move on the same spring, so their parts add up to 1, also when the next
 * one comes while two still roll.
 */
private class CountWidth(
    val part: State<Float>,
) {
    /** Known once the count is measured, which is before the badge asks. */
    var whole = 0
}

/** Keeps the content's own width in [width], whatever room there is for it. */
private fun Modifier.measuredFor(width: CountWidth): Modifier =
    layout { measurable, constraints ->
        val content = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
        width.whole = content.width
        layout(constraints.constrainWidth(content.width), content.height) { content.place(0, 0) }
    }

/** As wide as the parts of [counts], the content's, are together; read in the layout phase. */
private fun Modifier.asWideAs(counts: List<CountWidth>): Modifier =
    layout { measurable, constraints ->
        val content = measurable.measure(constraints)
        val width = counts.fold(0f) { sum, count -> sum + count.whole * count.part.value }
        layout(width.roundToInt().coerceAtLeast(0), content.height) { content.place(0, 0) }
    }

/** The [part] of the content's width, from 0 to 1, read in the layout phase; the content starts where this does. */
internal fun Modifier.partOfWidth(part: State<Float>): Modifier =
    layout { measurable, constraints ->
        val content = measurable.measure(constraints)
        val width = (content.width * part.value).roundToInt().coerceAtLeast(0)
        layout(width, content.height) { content.placeRelative(0, 0) }
    }

/** A count on one line, whatever room there is for it. */
@Composable
private fun CountText(
    text: String,
    modifier: Modifier = Modifier,
) = Text(text, modifier, softWrap = false, maxLines = 1)

/**
 * [content] while [shown]: it pops in and out in place ([popIn], [popOut]) when [shown] changes, or comes and goes as
 * [enter] and [exit] say; at rest it is [content] alone or nothing ([AnimatedOnChange]).
 */
@Composable
internal fun ShownOnChange(
    shown: Boolean,
    enter: EnterTransition? = null,
    exit: ExitTransition? = null,
    content: @Composable () -> Unit,
) {
    AnimatedOnChange(
        target = shown,
        animated = { transition ->
            val motion = MaterialTheme.motionScheme
            transition.AnimatedVisibility(
                visible = { it },
                enter = enter ?: popIn(motion),
                exit = exit ?: popOut(motion),
            ) { content() }
        },
    ) { if (it) content() }
}
