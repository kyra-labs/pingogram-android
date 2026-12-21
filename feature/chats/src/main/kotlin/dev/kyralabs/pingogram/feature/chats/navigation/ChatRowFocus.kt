package dev.kyralabs.pingogram.feature.chats.navigation

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusRequesterModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.requestFocus
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.findNearestAncestor
import kotlinx.coroutines.launch

/**
 * Gives a chat's row in the chat list ([ChatListPane]) the focus: the row of the conversation that covered the list,
 * once Back uncovers it, so the keyboard does not start again from the top of the screen. Rows take it only in the
 * keyboard's input mode, as any focus request. Only the list shown takes part ([rowFocusList]), and only its rows on
 * screen; the rows register with their list as they attach ([rowFocus]), composing nothing for it. A row that leaves
 * the list with the focus hands it to the list's first row on screen, so the keyboard keeps its place in the list.
 */
@Stable
class ChatRowFocus {
    /** The list shown, whose rows on screen can take the focus. */
    internal var list: RowFocusListNode? = null

    /** Focuses chat [chatId]'s row if the list shows it on screen; false if not (scrolled out, or left the list). */
    fun focus(chatId: Long): Boolean = list?.focus(chatId) == true

    /** Focuses the list's first row on screen, never the header above it; false if it shows no row. */
    fun focusFirstRow(): Boolean = list?.focus(chatId = null) == true
}

/** The [ChatRowFocus] the list shown registers with, provided once; null for none (the archive, other lists). */
internal val LocalChatRowFocus = staticCompositionLocalOf<ChatRowFocus?> { null }

/** The list [listState] shows, whose rows ([rowFocus]) [focus] can give the focus to while it is the [active] one. */
internal fun Modifier.rowFocusList(
    focus: ChatRowFocus?,
    listState: LazyListState,
    active: Boolean,
): Modifier = if (focus == null) this else this then RowFocusListElement(focus, listState, active)

/** The row of chat [chatId], which its list's [ChatRowFocus] ([rowFocusList]) can give the focus to. */
internal fun Modifier.rowFocus(chatId: Long): Modifier = this then RowFocusElement(chatId)

private data class RowFocusListElement(
    val focus: ChatRowFocus,
    val listState: LazyListState,
    val active: Boolean,
) : ModifierNodeElement<RowFocusListNode>() {
    override fun create() = RowFocusListNode(focus, listState, active)

    override fun update(node: RowFocusListNode) = node.update(focus, listState, active)
}

/** A list's rows by chat, kept whether the list is shown or not, so a page coming in registers no row again. */
internal class RowFocusListNode(
    private var focus: ChatRowFocus,
    private var listState: LazyListState,
    private var active: Boolean,
) : Modifier.Node(),
    TraversableNode,
    FocusEventModifierNode {
    override val traverseKey: Any get() = TraverseKey

    private val rows = HashMap<Long, FocusRequesterModifierNode>()

    /** Whether the focus is in the list. */
    private var hasFocus = false

    /** Focuses chat [chatId]'s row on screen, or with no [chatId] the first row on screen; false if none. */
    fun focus(chatId: Long?): Boolean {
        val row =
            if (chatId == null) {
                listState.layoutInfo.visibleItemsInfo.firstNotNullOfOrNull { rows[it.key as? Long] }
            } else {
                rows[chatId].takeIf { listState.shows(chatId) }
            }
        return row?.requestFocus() == true
    }

    override fun onFocusEvent(focusState: FocusState) {
        hasFocus = focusState.hasFocus
    }

    /**
     * Chat [chatId]'s row lost the focus. If it lost it by leaving the list (the list catches up after Back,
     * `ChatOverList`, or the chat left it), the focus went nowhere: the list's first row on screen takes it, once this
     * frame is done. A row on its way out loses the focus before or after it leaves, so this checks only afterwards.
     */
    fun rowLostFocus(chatId: Long) {
        if (!isAttached) return
        coroutineScope.launch {
            if (hasFocus || listState.shows(chatId)) return@launch
            focus(chatId = null)
        }
    }

    fun attach(
        chatId: Long,
        row: FocusRequesterModifierNode,
    ) {
        rows[chatId] = row
    }

    fun detach(
        chatId: Long,
        row: FocusRequesterModifierNode,
    ) {
        rows.remove(chatId, row)
    }

    fun update(
        focus: ChatRowFocus,
        listState: LazyListState,
        active: Boolean,
    ) {
        leave()
        this.focus = focus
        this.listState = listState
        this.active = active
        if (isAttached) join()
    }

    override fun onAttach() = join()

    override fun onDetach() = leave()

    private fun join() {
        if (active) focus.list = this
    }

    private fun leave() {
        if (focus.list === this) focus.list = null
    }

    companion object TraverseKey
}

/** Whether this list shows chat [chatId]'s row on screen. */
private fun LazyListState.shows(chatId: Long): Boolean = layoutInfo.visibleItemsInfo.any { it.key == chatId }

private data class RowFocusElement(
    val chatId: Long,
) : ModifierNodeElement<RowFocusNode>() {
    override fun create() = RowFocusNode(chatId)

    override fun update(node: RowFocusNode) = node.update(chatId)
}

private class RowFocusNode(
    private var chatId: Long,
) : Modifier.Node(),
    FocusRequesterModifierNode,
    FocusEventModifierNode {
    private var list: RowFocusListNode? = null

    /** Whether the focus is in this row. */
    private var focused = false

    override fun onFocusEvent(focusState: FocusState) {
        if (focused && !focusState.hasFocus) list?.rowLostFocus(chatId)
        focused = focusState.hasFocus
    }

    override fun onAttach() {
        list = findNearestAncestor(RowFocusListNode.TraverseKey) as? RowFocusListNode
        list?.attach(chatId, this)
    }

    override fun onDetach() {
        list?.detach(chatId, this)
        if (focused) list?.rowLostFocus(chatId)
        focused = false
        list = null
    }

    fun update(chatId: Long) {
        list?.detach(this.chatId, this)
        this.chatId = chatId
        list?.attach(chatId, this)
    }
}
