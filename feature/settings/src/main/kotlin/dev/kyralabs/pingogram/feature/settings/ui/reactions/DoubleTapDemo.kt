package dev.kyralabs.pingogram.feature.settings.ui.reactions

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.util.lerp
import dev.kyralabs.pingogram.core.domain.model.DoubleTapAction
import dev.kyralabs.pingogram.core.ui.theme.VividAvatarPalette
import dev.kyralabs.pingogram.core.ui.theme.chatStyle
import dev.kyralabs.pingogram.core.ui.theme.pingogramColors
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.ui.demo.ChoiceDemo
import dev.kyralabs.pingogram.feature.settings.ui.demo.DemoFrame
import dev.kyralabs.pingogram.feature.settings.ui.demo.DemoLine
import dev.kyralabs.pingogram.feature.settings.ui.demo.PlayOnPick
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * What a double tap does to a message (`docs/DESIGN_SYSTEM.md` §6, "Double-tap to react"): a drawn bubble, the user's
 * own if [outgoing], resting as [action] leaves it: with the quick [reaction] on its corner (a heart where it is a
 * custom emoji), over the strip of a reply, or as it was. Another action plays two quick taps and what follows.
 */
@Composable
internal fun DoubleTapDemo(
    outgoing: Boolean,
    action: DoubleTapAction,
    reaction: String?,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    val demo = remember(motion) { DoubleTapMotion(action, motion) }
    PlayOnPick(demo, action)
    val spacing = MaterialTheme.spacing
    DemoFrame(modifier) {
        Layout(
            content = {
                DemoMessage(outgoing, demo)
                DemoReaction(reaction)
                DemoReplyStrip()
            },
        ) { (messageMeasurable, reactionMeasurable, stripMeasurable), constraints ->
            val margin = spacing.medium.roundToPx()
            val width = constraints.maxWidth
            val inside = Constraints(maxWidth = width - margin * 2)
            val message = messageMeasurable.measure(inside)
            val reacted = reactionMeasurable.measure(inside)
            val strip = stripMeasurable.measure(inside.copy(minWidth = inside.maxWidth))
            // The badge hangs from the bubble's far corner, over its edge, as in a conversation.
            val hanging = reacted.height - spacing.small.roundToPx()
            // The strip's room is kept, so the page below stays where it is whatever is picked.
            val height = message.height + maxOf(hanging, strip.height + margin) + margin * 2
            val resting = minOf((height - message.height) / 2, height - margin - hanging - message.height)
            layout(width, height) {
                val x = if (outgoing) width - margin - message.width else margin
                val y = lerp(resting, margin, demo.replying)
                message.placeRelative(x, y)
                reacted.placeRelativeWithLayer(
                    x = if (outgoing) x else x + message.width - reacted.width,
                    y = y + message.height + hanging - reacted.height,
                ) {
                    scaleX = demo.reacted
                    scaleY = demo.reacted
                }
                strip.placeRelative(margin, lerp(height, height - margin - strip.height, demo.replying))
            }
        }
    }
}

/** The bubble that is tapped, others' beside its sender's avatar. */
@Composable
private fun DemoMessage(
    outgoing: Boolean,
    demo: DoubleTapMotion,
) {
    val spacing = MaterialTheme.spacing
    val sizes = MaterialTheme.sizes
    val colors = with(MaterialTheme.pingogramColors) { if (outgoing) outgoingBubble else incomingBubble }
    val shape = MaterialTheme.chatStyle.bubbleShapes.of(outgoing, joinsPrevious = false, joinsNext = false)
    Row(
        modifier = Modifier.fillMaxWidth(MESSAGE_WIDTH),
        horizontalArrangement = Arrangement.spacedBy(spacing.small),
        verticalAlignment = Alignment.Bottom,
    ) {
        if (!outgoing) {
            val avatar = VividAvatarPalette.of(AVATAR_ID).container
            Box(Modifier.size(sizes.avatarExtraSmall).background(avatar, CircleShape))
        }
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .background(colors.container, shape)
                    .drawWithContent {
                        drawContent()
                        drawCircle(colors.accent, sizes.contentIcon.toPx() / 2, alpha = demo.tap * TAP_OPACITY)
                    }.padding(horizontal = spacing.large, vertical = spacing.medium),
            verticalArrangement = Arrangement.spacedBy(spacing.small),
        ) {
            DemoLine(1f, colors.content)
            DemoLine(SHORT_LINE, colors.content)
        }
    }
}

/** The user's own [reaction] as a conversation's badge, ringed in `primary`; a heart for a custom emoji. */
@Composable
private fun DemoReaction(reaction: String?) {
    val colors = MaterialTheme.colorScheme
    val sizes = MaterialTheme.sizes
    Box(
        modifier =
            Modifier
                .defaultMinSize(sizes.reactionBadge, sizes.reactionBadge)
                .background(colors.primary, CircleShape)
                .padding(sizes.reactionBadgeRing)
                .background(colors.secondaryContainer, CircleShape)
                .padding(horizontal = MaterialTheme.spacing.extraSmall),
        contentAlignment = Alignment.Center,
    ) {
        if (reaction != null) {
            Text(reaction, style = MaterialTheme.typography.titleMedium)
        } else {
            Icon(
                painterResource(UiR.drawable.ic_favorite_filled),
                contentDescription = null,
                modifier = Modifier.size(sizes.inlineIconSmall),
                tint = colors.onSecondaryContainer,
            )
        }
    }
}

/** The strip above the message field that says what is being answered. */
@Composable
private fun DemoReplyStrip() {
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    Row(
        modifier =
            Modifier
                .background(colors.secondaryContainer, MaterialTheme.shapes.largeIncreased)
                .padding(horizontal = spacing.medium, vertical = spacing.small),
        horizontalArrangement = Arrangement.spacedBy(spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(UiR.drawable.ic_reply), contentDescription = null, tint = colors.onSecondaryContainer)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.small)) {
            DemoLine(SHORT_LINE, colors.onSecondaryContainer)
            DemoLine(1f, colors.onSecondaryContainer)
        }
        Icon(painterResource(UiR.drawable.ic_close), contentDescription = null, tint = colors.onSecondaryContainer)
    }
}

/** How far each part of the demo has come, all from 0 to 1: the finger's [tap], the badge [reacted], [replying]. */
@Stable
internal class DoubleTapMotion(
    action: DoubleTapAction,
    private val motion: MotionScheme,
) : ChoiceDemo<DoubleTapAction> {
    private val finger = Animatable(0f)
    private val badge = Animatable(if (action == DoubleTapAction.React) 1f else 0f)

    // A spring ends within 0.01 of where it goes: in hundredths of the way the strip lands without a last jump.
    private val strip = Animatable(if (action == DoubleTapAction.Reply) WHOLE_WAY else 0f)

    val tap: Float get() = finger.value
    val reacted: Float get() = badge.value
    val replying: Float get() = strip.value / WHOLE_WAY

    override suspend fun rest(choice: DoubleTapAction) {
        finger.snapTo(0f)
        badge.snapTo(if (choice == DoubleTapAction.React) 1f else 0f)
        strip.snapTo(if (choice == DoubleTapAction.Reply) WHOLE_WAY else 0f)
    }

    override suspend fun play(choice: DoubleTapAction): Unit =
        coroutineScope {
            // What the last choice left goes as the finger comes, and what this one brings takes over from there.
            launch { badge.animateTo(0f, motion.fastEffectsSpec()) }
            launch { strip.animateTo(0f, motion.defaultSpatialSpec()) }
            repeat(2) {
                finger.animateTo(1f, motion.fastEffectsSpec())
                finger.animateTo(0f, motion.fastEffectsSpec())
            }
            when (choice) {
                DoubleTapAction.React -> badge.animateTo(1f, motion.fastSpatialSpec())
                DoubleTapAction.Reply -> strip.animateTo(WHOLE_WAY, motion.defaultSpatialSpec())
                DoubleTapAction.Nothing -> Unit
            }
        }
}

/** Whose avatar color the sender has: any id does. */
private const val AVATAR_ID = 4L
private const val MESSAGE_WIDTH = 0.6f
private const val SHORT_LINE = 0.6f

/** What is under the finger shows through it. */
private const val TAP_OPACITY = 0.5f

/** How far the reply strip moves for its spring, from 0. */
private const val WHOLE_WAY = 100f
