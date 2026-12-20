package dev.kyralabs.pingogram.feature.chats.ui

import dev.kyralabs.pingogram.feature.chats.navigation.HeaderPage

/**
 * The Chats header's buttons that come and go before search (`docs/DESIGN_SYSTEM.md` §6 "Chat list top bar"), in the
 * order they sit in the bar, with the page each grows into ([page], none for the archive and the proxy). Where the
 * bar is too narrow for all of them, the last move into its overflow menu first ([HeaderButtons]): the proxy, then
 * Downloads, Unanswered, Drafts, Mentions & replies and the hidden archive.
 */
internal enum class HeaderButton(
    val page: HeaderPage?,
) {
    Archive(null),
    Mentions(HeaderPage.Mentions),
    Drafts(HeaderPage.Drafts),
    Unanswered(HeaderPage.Unanswered),
    Downloads(HeaderPage.Downloads),
    Proxy(null),
    ;

    companion object {
        /** The buttons that show, in their order: Mentions & replies always, the others while they have something. */
        fun shown(
            hiddenArchive: Boolean,
            drafts: Boolean,
            unanswered: Boolean,
            downloads: Boolean,
            proxy: Boolean,
        ): List<HeaderButton> =
            buildList {
                if (hiddenArchive) add(Archive)
                add(Mentions)
                if (drafts) add(Drafts)
                if (unanswered) add(Unanswered)
                if (downloads) add(Downloads)
                if (proxy) add(Proxy)
            }

        /**
         * How many of the buttons [widths] wide Material's `AppBarRow` lays out in [maxWidth], the rest going into
         * its menu behind an overflow button [overflowWidth] wide, as its measure policy does: each button fits in
         * what is left beside the overflow button, the last one also in the overflow button's room, and the first
         * that does not fit ends the row.
         */
        fun inRow(
            widths: List<Int>,
            overflowWidth: Int,
            maxWidth: Int,
        ): Int {
            var left = maxWidth - overflowWidth
            widths.forEachIndexed { index, width ->
                val last = index == widths.lastIndex
                if (width > left && !(last && width <= left + overflowWidth)) return index
                left -= width
            }
            return widths.size
        }
    }
}
