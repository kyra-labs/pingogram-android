package dev.kyralabs.pingogram.feature.chats.navigation

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.kyralabs.pingogram.core.ui.transition.FullBleedShape
import dev.kyralabs.pingogram.core.ui.transition.containerTransform

/**
 * The pages the Chats tab's header opens from a button of its own (`docs/DESIGN_SYSTEM.md` §5, §6 "Chat list top
 * bar"): Catch-up from its chip, Mentions & replies, Drafts, Unanswered and Downloads from their buttons. Each grows
 * out of its button and shrinks back into it as search does ([searchButtonTransform]): a container transform through
 * the app's shared transition scope, the button in the Chats tab's destination and the page in its own, sharing their
 * bounds as one destination comes and the other goes. Each value is the key of its own transform.
 */
internal enum class HeaderPage { CatchUp, Mentions, Drafts, Unanswered, Downloads }

/**
 * Which [HeaderPage]s are about to open or composed, so a header button shares its bounds only then. The button's
 * side animates on the Chats tab destination's own transition; shared at other times, it would lengthen that
 * transition whatever else comes and goes, and a back gesture from a conversation would seek the chat list's way in
 * more slowly. Main thread only, as composition is.
 */
private object HeaderPages {
    private var opening by mutableStateOf<HeaderPage?>(null)
    private var openedFromMenu by mutableStateOf<HeaderPage?>(null)
    private val composed = mutableStateMapOf<HeaderPage, Int>()

    fun opening(
        page: HeaderPage,
        fromMenu: Boolean,
    ) {
        opening = page
        openedFromMenu = page.takeIf { fromMenu }
    }

    fun isShared(page: HeaderPage): Boolean = opening == page || page in composed

    /** Whether [page]'s button shares its bounds: while it opens or shows, unless it was opened from the menu. */
    fun isSharedByButton(page: HeaderPage): Boolean = isShared(page) && openedFromMenu != page

    /** The page opened from the header's overflow menu, while it opens or shows. */
    fun sharedByMenu(): HeaderPage? = openedFromMenu?.takeIf(::isShared)

    fun enter(page: HeaderPage) {
        composed[page] = (composed[page] ?: 0) + 1
        if (opening == page) opening = null
    }

    fun leave(page: HeaderPage) {
        val left = (composed[page] ?: 1) - 1
        if (left > 0) composed[page] = left else composed.remove(page)
    }
}

/**
 * [onClick] for [page]'s header button, or its item in the header's overflow menu ([fromMenu]): it marks the page as
 * opening first, so the button, or "More options" for the menu, shares its bounds from the page's first frame.
 */
internal fun opensHeaderPage(
    page: HeaderPage,
    onClick: () -> Unit,
    fromMenu: Boolean = false,
): () -> Unit =
    {
        HeaderPages.opening(page, fromMenu)
        onClick()
    }

/** The header button's side of [page]'s container transform, while the page opens or shows: its round corners. */
@Composable
internal fun Modifier.headerButtonTransform(page: HeaderPage): Modifier =
    containerTransform(
        page,
        shape = CircleShape,
        counterpartShape = FullBleedShape,
        enabled = HeaderPages.isSharedByButton(page),
    )

/**
 * The side of a page's container transform on the header's "More options", while a page opened from its overflow
 * menu opens or shows: the page grows out of it and shrinks back into it, as out of its own button.
 */
@Composable
internal fun Modifier.headerMenuTransform(): Modifier {
    val page = HeaderPages.sharedByMenu() ?: return this
    return key(page) {
        containerTransform(page, shape = CircleShape, counterpartShape = FullBleedShape)
    }
}

/** [page]'s own side: a whole screen, laid out once at its size and revealed as it grows, as search is. */
@Composable
internal fun Modifier.headerPageTransform(page: HeaderPage): Modifier {
    DisposableEffect(page) {
        HeaderPages.enter(page)
        onDispose { HeaderPages.leave(page) }
    }
    return containerTransform(page, shape = FullBleedShape, counterpartShape = CircleShape, fixedLayout = true)
}
