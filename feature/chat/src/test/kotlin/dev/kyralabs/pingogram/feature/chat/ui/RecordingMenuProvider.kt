package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.text.contextmenu.data.TextContextMenuData
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import kotlinx.coroutines.awaitCancellation

/** A text toolbar that keeps what a selection's menu offers, and stays shown until closed. */
internal class RecordingMenuProvider : TextContextMenuProvider {
    private var data: TextContextMenuData? = null
    private val items: List<TextContextMenuItem>
        get() = data?.components.orEmpty().filterIsInstance<TextContextMenuItem>()

    /** What the menu offers. */
    val labels: List<String> get() = items.map { it.label }

    override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) {
        data = dataProvider.data()
        awaitCancellation()
    }

    /** Taps the menu's item named [label]. */
    fun click(label: String) {
        items.single { it.label == label }.onClick(NoSession)
    }

    private object NoSession : TextContextMenuSession {
        override fun close() = Unit
    }
}
