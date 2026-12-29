package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import kotlinx.coroutines.flow.takeWhile
import dev.kyralabs.pingogram.core.ui.R as UiR

/** Whether the menu has the quick reactions, or the button that opens the picker alone: not while switched off. */
@Composable
internal fun MessageActionsSheet.showsReactions(): Boolean =
    MessageMenuItem.Reactions !in LocalSwitchedOffActions.current &&
        (reactions.isNotEmpty() || picker?.offersMore == true)

/**
 * [sheet]'s actions as the menu shows them, by what is switched off ([LocalSwitchedOffActions]). A menu that opens with
 * nothing left above "More" has none and shows them all. An answer that comes late joins under "More" only once no
 * finger is on the menu, so that nothing moves under one.
 */
@Composable
internal fun rememberMenuActions(
    sheet: MessageActionsSheet,
    more: MoreState,
): MenuActions {
    val switchedOff = LocalSwitchedOffActions.current
    val actions = remember(sheet.actions, sheet.canReact, switchedOff) { sheet.offeredActions(switchedOff) }
    val showsAll = remember { menuActions(actions, switchedOff).shown.isEmpty() }
    val now =
        remember(actions, switchedOff) {
            if (showsAll) MenuActions(actions) else menuActions(actions, switchedOff)
        }
    val underMore = remember { mutableStateOf(now.underMore) }
    if (!more.isTouched) underMore.value = now.underMore
    return MenuActions(now.shown, underMore.value)
}

/** Tells screen readers whether [more] is open; they open and close it as a tap does. */
internal fun Modifier.expandsMore(more: MoreState): Modifier =
    semantics {
        val toggle = {
            more.toggle()
            true
        }
        if (more.isOpen) collapse(action = toggle) else expand(action = toggle)
    }

/** The arrow at the end of "More": down, and up while it is open, turning on the fast spatial spring. */
@Composable
internal fun MoreArrow(more: MoreState) {
    val spring = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val turn by animateFloatAsState(if (more.isOpen) HALF_TURN else 0f, spring, label = "moreArrow")
    Icon(
        painter = painterResource(UiR.drawable.ic_keyboard_arrow_down),
        contentDescription = null,
        modifier = Modifier.graphicsLayer { rotationZ = turn },
    )
}

/**
 * The [actions] under "More", unfolding from below it as it opens and folding back as it closes; so does the width
 * they need where the menu is only as wide as its actions ([widensMenu]).
 */
@Composable
internal fun UnderMore(
    more: MoreState,
    widensMenu: Boolean = false,
    actions: @Composable () -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = more.isOpen,
        enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
        exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
    ) {
        val grown =
            transition.animateFloat({ motion.defaultSpatialSpec() }, label = "underMore") {
                if (it == EnterExitState.Visible) WHOLE else 0f
            }
        // Composed as "More" opens, while the menu is still as wide as without them.
        val closedWidth = remember { more.width }
        Column(if (widensMenu) Modifier.widensMenu(closedWidth) { grown.value } else Modifier) { actions() }
    }
}

/**
 * Has the menu [scroll] along as the actions under [more] unfold where it has no room for them, until "More" is at its
 * top; a touch ends it.
 */
@Composable
internal fun FollowMore(
    more: MoreState,
    scroll: ScrollState,
) {
    LaunchedEffect(more, scroll, more.isOpen) {
        if (!more.isOpen) return@LaunchedEffect
        snapshotFlow { minOf(scroll.maxValue, more.top).takeUnless { more.isTouched } }
            .takeWhile { it != null }
            .collect { end -> if (end != null && end > scroll.value) scroll.scrollTo(end) }
    }
}

private const val HALF_TURN = 180f
