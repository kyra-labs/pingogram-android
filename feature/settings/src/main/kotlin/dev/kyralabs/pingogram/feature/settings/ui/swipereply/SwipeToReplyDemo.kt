package dev.kyralabs.pingogram.feature.settings.ui.swipereply

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.util.lerp
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.ui.demo.ChoiceDemo
import dev.kyralabs.pingogram.feature.settings.ui.demo.DemoFrame
import dev.kyralabs.pingogram.feature.settings.ui.demo.DemoMessage
import dev.kyralabs.pingogram.feature.settings.ui.demo.DemoReplyStrip
import dev.kyralabs.pingogram.feature.settings.ui.demo.PlayOnPick
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * Which way a message is swiped to reply (`docs/DESIGN_SYSTEM.md` §6, "Swipe to reply"): a received message and the
 * user's own, resting as [direction] says: the one with room that way pushed aside, the reply circle behind it, over
 * the strip of a reply, or both in place. Another direction lets the message slide back, then swipes the other one.
 */
@Composable
internal fun SwipeToReplyDemo(
    direction: SwipeToReplyDirection,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    val demo = remember(motion) { SwipeToReplyMotion(direction, motion) }
    PlayOnPick(demo, direction)
    val spacing = MaterialTheme.spacing
    DemoFrame(modifier) {
        Layout(
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.small)) {
                    SwipedMessage(outgoing = false, demo)
                    SwipedMessage(outgoing = true, demo)
                }
                DemoReplyStrip()
            },
        ) { (messagesMeasurable, stripMeasurable), constraints ->
            val margin = spacing.medium.roundToPx()
            val width = constraints.maxWidth
            val messages = messagesMeasurable.measure(Constraints.fixedWidth(width))
            val strip = stripMeasurable.measure(Constraints.fixedWidth(width - margin * 2))
            // The strip's room is kept, so the page below stays where it is whatever is picked.
            val height = margin + messages.height + margin + strip.height + margin
            layout(width, height) {
                messages.placeRelative(0, lerp((height - messages.height) / 2, margin, demo.replying))
                strip.placeRelative(margin, lerp(height, height - margin - strip.height, demo.replying))
            }
        }
    }
}

/** A message that is swiped away from its own side, over the reply circle in the middle of the room it leaves. */
@Composable
private fun SwipedMessage(
    outgoing: Boolean,
    demo: SwipeToReplyMotion,
) {
    val distance = MaterialTheme.sizes.swipeReplyDistance
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (outgoing) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        ReplyCircle(
            Modifier
                .padding(horizontal = (distance - IconButtonDefaults.smallContainerSize().width) / 2)
                .graphicsLayer {
                    val shown = demo.pushed(outgoing).coerceIn(0f, 1f)
                    alpha = shown
                    scaleX = shown * demo.popped
                    scaleY = shown * demo.popped
                },
        )
        DemoMessage(
            outgoing = outgoing,
            modifier =
                Modifier
                    .offset {
                        val aside = (distance.toPx() * demo.pushed(outgoing)).roundToInt()
                        IntOffset(if (outgoing) -aside else aside, 0)
                    }.padding(horizontal = MaterialTheme.spacing.medium),
        )
    }
}

/** The conversation's reply icon in its circle, in the sizes of a small icon button. */
@Composable
private fun ReplyCircle(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier =
            modifier
                .size(IconButtonDefaults.smallContainerSize().width)
                .background(colors.surfaceContainerHighest, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(UiR.drawable.ic_reply),
            contentDescription = null,
            modifier = Modifier.size(IconButtonDefaults.smallIconSize),
            tint = colors.onSurfaceVariant,
        )
    }
}

/** How far each part of the demo has come: either message [pushed] aside, the circle [popped], the strip [replying]. */
@Stable
internal class SwipeToReplyMotion(
    direction: SwipeToReplyDirection,
    private val motion: MotionScheme,
) : ChoiceDemo<SwipeToReplyDirection> {
    private val received = way(direction == SwipeToReplyDirection.TowardEnd)
    private val own = way(direction == SwipeToReplyDirection.TowardStart)
    private val strip = way(direction != SwipeToReplyDirection.Off)
    private val circle = Animatable(circleOf(direction))

    /** The circle's size of its full one, as the conversation's grows. */
    val popped: Float get() = circle.value
    val replying: Float get() = strip.value / WHOLE_WAY

    /** From 0, the message in its place, to 1, swiped as far as it takes to reply, and on its spring a little past. */
    fun pushed(outgoing: Boolean): Float = (if (outgoing) own else received).value / WHOLE_WAY

    override suspend fun rest(choice: SwipeToReplyDirection) {
        received.snapTo(wayOf(choice == SwipeToReplyDirection.TowardEnd))
        own.snapTo(wayOf(choice == SwipeToReplyDirection.TowardStart))
        strip.snapTo(wayOf(choice != SwipeToReplyDirection.Off))
        circle.snapTo(circleOf(choice))
    }

    override suspend fun play(choice: SwipeToReplyDirection): Unit =
        coroutineScope {
            listOf(received, own, strip)
                .map { launch { it.animateTo(0f, motion.defaultSpatialSpec()) } }
                .plus(launch { circle.animateTo(UNARMED_CIRCLE, motion.fastSpatialSpec()) })
                .joinAll()
            if (choice == SwipeToReplyDirection.Off) return@coroutineScope
            val swiped = if (choice == SwipeToReplyDirection.TowardEnd) received else own
            val armed = Job()
            launch {
                swiped.animateTo(WHOLE_WAY, motion.defaultSpatialSpec()) { if (value >= WHOLE_WAY) armed.complete() }
            }
            armed.join()
            launch { circle.animateTo(1f, motion.fastSpatialSpec()) }
            strip.animateTo(WHOLE_WAY, motion.defaultSpatialSpec())
        }

    private companion object {
        /** Of 100, so that the springs, which end within 0.01 of their target, end without a visible step. */
        const val WHOLE_WAY = 100f

        /** How big the circle is until the message is far enough to reply, of its full size, as in a conversation. */
        const val UNARMED_CIRCLE = 0.7f

        fun wayOf(gone: Boolean): Float = if (gone) WHOLE_WAY else 0f

        /** What goes back ends as it is in its place, without swinging past it. */
        fun way(gone: Boolean) = Animatable(wayOf(gone)).apply { updateBounds(lowerBound = 0f) }

        fun circleOf(direction: SwipeToReplyDirection): Float =
            if (direction == SwipeToReplyDirection.Off) UNARMED_CIRCLE else 1f
    }
}
