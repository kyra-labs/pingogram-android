package dev.kyralabs.pingogram.feature.chats.navigation

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.kyralabs.pingogram.core.ui.transition.FullBleedShape
import dev.kyralabs.pingogram.core.ui.transition.containerTransform

/**
 * The pages the Chats tab's header opens from a chip of its own (`docs/DESIGN_SYSTEM.md` §5, §6 "Chat list top
 * bar"): Catch-up, Mentions & replies, Drafts, Unanswered and Downloads. Each grows out of its chip and shrinks back
 * into it as search does from its button ([searchButtonTransform]): a container transform through the app's shared
 * transition scope, the chip in the Chats tab's destination and the page in its own, sharing their bounds as one
 * destination comes and the other goes. Each value is the key of its own transform.
 */
internal enum class HeaderPage { CatchUp, Mentions, Drafts, Unanswered, Downloads }

/**
 * Which [HeaderPage]s are about to open or composed, so a header chip shares its bounds only then. The chip's
 * side animates on the Chats tab destination's own transition; shared at other times, it would lengthen that
 * transition whatever else comes and goes, and a back gesture from a conversation would seek the chat list's way in
 * more slowly. Main thread only, as composition is.
 */
private object HeaderPages {
    private var opening by mutableStateOf<HeaderPage?>(null)
    private val composed = mutableStateMapOf<HeaderPage, Int>()

    fun opening(page: HeaderPage) {
        opening = page
    }

    fun isShared(page: HeaderPage): Boolean = opening == page || page in composed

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
 * [onClick] for [page]'s header chip: it marks the page as opening first, so the chip shares its bounds from the
 * page's first frame.
 */
internal fun opensHeaderPage(
    page: HeaderPage,
    onClick: () -> Unit,
): () -> Unit =
    {
        HeaderPages.opening(page)
        onClick()
    }

/**
 * The header chip's side of [page]'s container transform, while the page opens or shows: the chip's shape and, as the
 * page closes into it, never less than the size it has in the header. It goes on what the chip draws, inside its touch
 * height (`HeaderButton`): around it, the chip would be drawn as tall as its touches reach while the bounds are shared.
 */
@Composable
internal fun Modifier.headerButtonTransform(page: HeaderPage): Modifier =
    containerTransform(
        page,
        shape = page.chipShape(),
        counterpartShape = FullBleedShape,
        enabled = HeaderPages.isShared(page),
        keepsRestingSize = true,
    )

/** [page]'s own side: a whole screen, laid out once at its size and revealed as it grows, as search is. */
@Composable
internal fun Modifier.headerPageTransform(page: HeaderPage): Modifier {
    DisposableEffect(page) {
        HeaderPages.enter(page)
        onDispose { HeaderPages.leave(page) }
    }
    return containerTransform(page, shape = FullBleedShape, counterpartShape = page.chipShape(), fixedLayout = true)
}

/**
 * The shape of the chip [this] page grows out of: Catch-up's round button, or the header's assist chips' own corners,
 * the theme's small shape that `AssistChipDefaults.shape` is (owner decision 2026-12-21).
 */
@Composable
@ReadOnlyComposable
private fun HeaderPage.chipShape(): CornerBasedShape =
    if (this == HeaderPage.CatchUp) CircleShape else MaterialTheme.shapes.small
