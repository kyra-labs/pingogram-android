package dev.kyralabs.pingogram.feature.chats.ui

import android.content.res.Resources
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.toOffset
import dev.kyralabs.pingogram.feature.chats.R
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * What a folder tab's menu offers (`docs/DESIGN_SYSTEM.md` §6 "Folder tabs"): editing the folder (or the folders, on
 * "All chats") where the app has a folder editor, and marking every chat of its list as read while any is unread.
 */
internal enum class FolderTabAction(
    @param:DrawableRes val icon: Int,
) {
    EditFolder(UiR.drawable.ic_edit),
    MarkAllAsRead(UiR.drawable.ic_mark_chat_read),
}

/** The label of [action] on [tab]: "Edit folders" on "All chats", which edits them all. */
@StringRes
internal fun FolderTab.labelOf(action: FolderTabAction): Int =
    when (action) {
        FolderTabAction.EditFolder -> {
            if (this is FolderTab.AllChats) R.string.chat_list_edit_folders else R.string.chat_list_edit_folder
        }

        FolderTabAction.MarkAllAsRead -> {
            R.string.chat_list_mark_all_as_read
        }
    }

/** The actions of [tab]'s menu, in their order; empty means no menu, as on "Keyword alerts". */
internal fun FolderTab.actions(canEditFolders: Boolean): ImmutableList<FolderTabAction> =
    listOfNotNull(
        FolderTabAction.EditFolder.takeIf { canEditFolders && this !is FolderTab.KeywordAlerts },
        FolderTabAction.MarkAllAsRead.takeIf { hasUnread },
    ).toImmutableList()

/**
 * Which tab's menu is [open] (read by composition only where the menu shows), and where each tab is ([anchors], written
 * in the layout phase and read only for a menu), so the menu shows below the tab without a layout around each of the
 * group's buttons.
 */
@Stable
internal class FolderTabMenuState {
    var open by mutableStateOf<OpenTabMenu?>(null)

    /** The tabs' places, by index; not observed. */
    val anchors = HashMap<Int, LayoutCoordinates>()

    /** The tabs' container, which the menu's anchor is placed in; not observed. */
    var container: LayoutCoordinates? = null

    /** The menu of the tab at [index], open below where the tab is now. */
    fun menuOf(index: Int): OpenTabMenu? =
        anchors[index]?.takeIf { it.isAttached }?.let { tab ->
            OpenTabMenu(index, IntRect(tab.positionInParent().round(), tab.size))
        }
}

/** The menu of the tab at [index], below [tabInRow]: the tab's place at rest in the row of tabs, which scrolls. */
@Immutable
internal class OpenTabMenu(
    val index: Int,
    val tabInRow: IntRect,
)

/**
 * The actions of one tab's menu ([actions], none while the tab is disabled), their names for screen readers
 * ([labels], read only when the semantics are) and what runs one ([onAction]).
 */
internal class FolderTabActions(
    val actions: ImmutableList<FolderTabAction>,
    val labels: () -> List<String>,
    val onAction: (FolderTabAction) -> Unit,
)

/**
 * The tab at [index] of [state]: its place for the menu's anchor, and, while it has [actions], its menu on a long press
 * (with the `LongPress` haptic, from [haptics]) or a right click ([opensMenuOnLongPress]), and the actions as screen
 * readers' custom actions. Modifies the tab's outermost node, so it keeps whatever semantics the tab sets on itself.
 */
internal fun Modifier.folderTabMenu(
    state: FolderTabMenuState,
    index: Int,
    actions: FolderTabActions,
    haptics: HapticFeedback,
): Modifier {
    val placed = onPlaced { state.anchors[index] = it }
    if (actions.actions.isEmpty()) return placed
    return placed
        .opensMenuOnLongPress(state, index, haptics)
        .semantics {
            val names = actions.labels()
            customActions =
                actions.actions.mapIndexed { position, action ->
                    CustomAccessibilityAction(names[position]) {
                        actions.onAction(action)
                        true
                    }
                }
        }
}

/** Keeps the container of the tabs in [state], for the menu's anchor ([FolderTabMenuAnchor]). */
internal fun Modifier.folderTabMenuContainer(state: FolderTabMenuState): Modifier = onPlaced { state.container = it }

/**
 * The open menu of [tabs] in [state], if any: an expressive [DropdownMenuPopup] below its tab, one group of the tab's
 * [FolderTabAction]s with their icons. Choosing one closes the menu and calls [onAction] with the tab. Placed over the
 * tab's place at rest ([OpenTabMenu.tabInRow]), from the top left of the tabs' container, where [modifier] must align
 * it.
 */
@Composable
internal fun FolderTabMenuAnchor(
    state: FolderTabMenuState,
    tabs: ImmutableList<FolderTab>,
    canEditFolders: Boolean,
    onAction: (FolderTab, FolderTabAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val open = state.open ?: return
    val tab = tabs.getOrNull(open.index) ?: return
    val actions = tab.actions(canEditFolders)
    Box(modifier.overTab(state, open)) {
        DropdownMenuPopup(expanded = actions.isNotEmpty(), onDismissRequest = { state.open = null }) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 1)) {
                actions.forEachIndexed { position, action ->
                    DropdownMenuItem(
                        onClick = {
                            state.open = null
                            onAction(tab, action)
                        },
                        text = { Text(stringResource(tab.labelOf(action))) },
                        shape = MenuDefaults.itemShape(position, actions.size).shape,
                        leadingIcon = { Icon(painter = painterResource(action.icon), contentDescription = null) },
                    )
                }
            }
        }
    }
}

/**
 * Lays this anchor out over the tab of [menu] at rest, where the row of [state]'s tabs is in the container. That is
 * read as the container places the anchor, after the row: also at a new width of the bar with the menu open.
 */
private fun Modifier.overTab(
    state: FolderTabMenuState,
    menu: OpenTabMenu,
): Modifier =
    layout { measurable, _ ->
        val placeable = measurable.measure(Constraints.fixed(menu.tabInRow.width, menu.tabInRow.height))
        layout(placeable.width, placeable.height) {
            val container = state.container?.takeIf { it.isAttached }
            val row = state.anchors[menu.index]?.takeIf { it.isAttached }?.parentLayoutCoordinates
            if (container != null && row != null) {
                placeable.place(container.localPositionOf(row, menu.tabInRow.topLeft.toOffset()).round())
            }
        }
    }

/**
 * Opens tab [index]'s menu in [state] once the pointer has stayed down, without moving beyond the touch slop, for the
 * long-press timeout (with the `LongPress` haptic), or at once for a mouse's secondary button (a right click), and
 * then consumes the rest of the gesture. It watches the pointer before the tab does (the initial pass), so the tab
 * sees the release consumed and is not selected; a scroll of the tabs that starts first cancels it. A press that stops
 * the tabs' fling only stops it, as in Telegram's apps: their scrolling consumes such a press before the tabs see it,
 * and it opens nothing here. The menu's place is the tab's as the pointer goes down, before the press makes the tab
 * larger. Keyed by what it reads only, so recomposing the tab never restarts a gesture under way.
 */
private fun Modifier.opensMenuOnLongPress(
    state: FolderTabMenuState,
    index: Int,
    haptics: HapticFeedback,
): Modifier =
    pointerInput(state, index, haptics) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            // The tabs' scrolling consumed it: it stops their fling, and does nothing else.
            if (down.isConsumed) return@awaitEachGesture
            val menu = state.menuOf(index)
            if (currentEvent.buttons.isSecondaryPressed) {
                down.consume()
                state.open = menu
                consumeUntilUp()
            } else if (awaitLongPress(down)) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                state.open = menu
                consumeUntilUp()
            }
        }
    }

/**
 * Whether the pointer that went [down] stays down, alone and within the touch slop, for the long-press timeout.
 * Watches the initial pass and consumes nothing.
 */
internal suspend fun AwaitPointerEventScope.awaitLongPress(down: PointerInputChange): Boolean {
    val ended =
        withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                val holds =
                    change != null &&
                        change.pressed &&
                        !change.isConsumed &&
                        event.changes.size == 1 &&
                        (change.position - down.position).getDistance() <= viewConfiguration.touchSlop
            } while (holds)
        }
    // No end within the timeout: a long press.
    return ended == null
}

/** Consumes every change in the initial pass until all pointers are up, so the tab takes no tap. */
internal suspend fun AwaitPointerEventScope.consumeUntilUp() {
    do {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        event.changes.forEach { it.consume() }
    } while (event.changes.any { it.pressed })
}

/**
 * What the tabs need besides themselves: whether they are [enabled], and for their menus its [state], whether folders
 * can be edited, the haptics and resources of the screen, and what an action does.
 */
internal class TabMenu(
    val state: FolderTabMenuState,
    val canEditFolders: Boolean,
    val enabled: Boolean,
    val haptics: HapticFeedback,
    val resources: Resources,
    val onAction: (FolderTab, FolderTabAction) -> Unit,
)

/** Tab [index]'s long press, right click and custom actions for its menu ([folderTabMenu]). */
internal fun Modifier.tabMenu(
    menu: TabMenu,
    tab: FolderTab,
    index: Int,
): Modifier {
    // Disabled tabs have no menu.
    val actions = if (menu.enabled) tab.actions(menu.canEditFolders) else persistentListOf()
    return folderTabMenu(
        state = menu.state,
        index = index,
        actions =
            FolderTabActions(
                actions = actions,
                labels = { actions.map { menu.resources.getString(tab.labelOf(it)) } },
                onAction = { menu.onAction(tab, it) },
            ),
        haptics = menu.haptics,
    )
}
