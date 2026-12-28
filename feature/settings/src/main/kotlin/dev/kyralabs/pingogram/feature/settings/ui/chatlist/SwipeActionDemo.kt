package dev.kyralabs.pingogram.feature.settings.ui.chatlist

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import dev.kyralabs.pingogram.core.domain.repository.SwipeAction
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.ui.demo.ChoiceDemo
import dev.kyralabs.pingogram.feature.settings.ui.demo.DemoChatRow
import dev.kyralabs.pingogram.feature.settings.ui.demo.PlayOnPick
import dev.kyralabs.pingogram.feature.settings.ui.settingsPageColor
import dev.kyralabs.pingogram.feature.settings.ui.settingsRowColors
import kotlin.math.roundToInt
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * What a swipe toward [side] does (`docs/DESIGN_SYSTEM.md` §6, "Swipe actions"): a drawn chat row pushed aside, resting
 * over the icon and short label of [action] on the colors the chat list has for it. Another action lets the row slide
 * back, takes the place behind it and slides it out again; for "Nothing" the row moves a little and returns. Unless
 * [enabled] it is as faint as the disabled rows below it. Decorative: the rows say it for screen readers.
 */
@Composable
internal fun SwipeActionDemo(
    side: SwipeSide,
    action: SwipeAction,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    val demo = remember(motion) { SwipeDemo(action, motion) }
    PlayOnPick(demo, action)
    val reveal = demo.behind.reveal()
    val shape = MaterialTheme.shapes.large
    val towardEnd = side == SwipeSide.End
    Layout(
        content = {
            Behind(demo.behind, reveal, iconFirst = towardEnd)
            DemoChatRow(Modifier.background(settingsPageColor(), shape))
        },
        modifier =
            modifier
                .clearAndSetSemantics {}
                .alpha(if (enabled) 1f else settingsRowColors().disabledContentColor.alpha)
                .clip(shape)
                .background(reveal?.container ?: Color.Transparent),
    ) { (behindMeasurable, rowMeasurable), constraints ->
        val width = constraints.maxWidth
        val behind = behindMeasurable.measure(Constraints(maxWidth = width))
        val row = rowMeasurable.measure(Constraints(minWidth = width, maxWidth = width, minHeight = behind.height))
        layout(width, row.height) {
            behind.placeRelative(
                x = if (towardEnd) 0 else width - behind.width,
                y = (row.height - behind.height) / 2,
            )
            val pushed = (behind.width * demo.pushed).roundToInt()
            row.placeRelative(x = if (towardEnd) pushed else -pushed, y = 0)
        }
    }
}

/**
 * The icon and label the row uncovers, as wide as it is pushed aside. Behind a row that does nothing there is only the
 * gap it moves over and back.
 */
@Composable
private fun Behind(
    action: SwipeAction,
    reveal: Reveal?,
    iconFirst: Boolean,
) {
    val spacing = MaterialTheme.spacing
    if (reveal == null) {
        Spacer(Modifier.width(spacing.large))
        return
    }
    Row(
        modifier = Modifier.padding(horizontal = spacing.extraLarge, vertical = spacing.medium),
        horizontalArrangement = Arrangement.spacedBy(spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val icon = @Composable { Icon(painterResource(reveal.icon), contentDescription = null, tint = reveal.content) }
        if (iconFirst) icon()
        Text(
            text = stringResource(action.shortLabelRes()),
            modifier = Modifier.weight(1f, fill = false),
            color = reveal.content,
            style = MaterialTheme.typography.labelLarge,
        )
        if (!iconFirst) icon()
    }
}

/** The drawn row: which action is [behind] it, and how far it is [pushed] aside. */
@Stable
internal class SwipeDemo(
    action: SwipeAction,
    private val motion: MotionScheme,
) : ChoiceDemo<SwipeAction> {
    var behind by mutableStateOf(action)
        private set

    private val slide = Animatable(restingPlace(action)).apply { updateBounds(IN_PLACE, furthestPlace(action)) }

    /** From 0, the row in its place, to 1, all that is behind it uncovered, and on its spring a little past that. */
    val pushed: Float get() = slide.value / UNCOVERED

    override suspend fun rest(choice: SwipeAction) {
        show(choice)
        slide.snapTo(restingPlace(choice))
    }

    override suspend fun play(choice: SwipeAction) {
        slideTo(IN_PLACE)
        show(choice)
        slideTo(UNCOVERED)
        if (choice == SwipeAction.None) slideTo(IN_PLACE)
    }

    private fun show(choice: SwipeAction) {
        behind = choice
        slide.updateBounds(IN_PLACE, furthestPlace(choice))
    }

    /** Ends at once where the row meets a bound: back in its place, and at the turn of "Nothing"'s little move. */
    private suspend fun slideTo(place: Float) {
        slide.animateTo(place, motion.defaultSpatialSpec())
    }

    private companion object {
        const val IN_PLACE = 0f

        /** Of 100, so that the spring, which ends within 0.01 of its target, ends without a visible step. */
        const val UNCOVERED = 100f

        fun restingPlace(action: SwipeAction): Float = if (action == SwipeAction.None) IN_PLACE else UNCOVERED

        /** Only a row that comes to rest pushed aside may swing past that on its spring. */
        fun furthestPlace(action: SwipeAction): Float? = UNCOVERED.takeIf { action == SwipeAction.None }
    }
}

/** What an action shows behind the row: its [icon] in [content] on [container]. */
private class Reveal(
    @param:DrawableRes val icon: Int,
    val container: Color,
    val content: Color,
)

/** The chat list's icon and colors for the action, null for "Nothing". */
@Composable
private fun SwipeAction.reveal(): Reveal? {
    val colors = MaterialTheme.colorScheme

    fun secondary(
        @DrawableRes icon: Int,
    ) = Reveal(icon, colors.secondaryContainer, colors.onSecondaryContainer)
    return when (this) {
        SwipeAction.Read -> secondary(UiR.drawable.ic_mark_chat_read)
        SwipeAction.Pin -> secondary(UiR.drawable.ic_push_pin)
        SwipeAction.Mute -> secondary(UiR.drawable.ic_notifications_off)
        SwipeAction.Archive -> Reveal(UiR.drawable.ic_archive, colors.tertiaryContainer, colors.onTertiaryContainer)
        SwipeAction.Delete -> Reveal(UiR.drawable.ic_delete, colors.errorContainer, colors.onErrorContainer)
        SwipeAction.None -> null
    }
}
