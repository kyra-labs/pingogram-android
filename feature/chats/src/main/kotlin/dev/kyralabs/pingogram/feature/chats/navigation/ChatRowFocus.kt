package dev.kyralabs.pingogram.feature.chats.navigation

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequesterModifierNode
import androidx.compose.ui.focus.requestFocus
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.findNearestAncestor

/**
 * Gives a chat's row in the chat list ([ChatListPane]) the focus: the row of the conversation that covered the list,
 * once Back uncovers it, so the keyboard does not start again from the top of the screen. Rows take it only in the
 * keyboard's input mode, as any focus request. Only the list shown takes part ([rowFocusList]), and only its rows on
 * screen; the rows register with their list as they attach ([rowFocus]), composing nothing for it.
 */
@Stable
class ChatRowFocus {
    /** The list shown, whose rows on screen can take the focus. */
    internal var list: RowFocusListNode? = null

    /** Focuses chat [chatId]'s row if the list shows it on screen; false if not (scrolled out, or left the list). */
    fun focus(chatId: Long): Boolean = list?.focus(chatId) == true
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
    TraversableNode {
    override val traverseKey: Any get() = TraverseKey

    private val rows = HashMap<Long, FocusRequesterModifierNode>()

    fun focus(chatId: Long): Boolean {
        val onScreen = listState.layoutInfo.visibleItemsInfo.any { it.key == chatId }
        return onScreen && rows[chatId]?.requestFocus() == true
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

private data class RowFocusElement(
    val chatId: Long,
) : ModifierNodeElement<RowFocusNode>() {
    override fun create() = RowFocusNode(chatId)

    override fun update(node: RowFocusNode) = node.update(chatId)
}

private class RowFocusNode(
    private var chatId: Long,
) : Modifier.Node(),
    FocusRequesterModifierNode {
    private var list: RowFocusListNode? = null

    override fun onAttach() {
        list = findNearestAncestor(RowFocusListNode.TraverseKey) as? RowFocusListNode
        list?.attach(chatId, this)
    }

    override fun onDetach() {
        list?.detach(chatId, this)
        list = null
    }

    fun update(chatId: Long) {
        list?.detach(this.chatId, this)
        this.chatId = chatId
        list?.attach(chatId, this)
    }
}
