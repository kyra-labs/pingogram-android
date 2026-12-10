package dev.kyralabs.pingogram.feature.chats.navigation

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.kyralabs.pingogram.core.ui.transition.FullBleedShape
import dev.kyralabs.pingogram.core.ui.transition.containerTransform

/**
 * The pages the Chats tab's header opens from a button of its own (`docs/DESIGN_SYSTEM.md` §5, §6 "Chat list top
 * bar"): Catch-up from its chip, Mentions & replies, Drafts and Unanswered from their buttons. Each grows out of its
 * button and shrinks back into it as search does ([searchButtonTransform]): a container transform through the app's
 * shared transition scope, the button in the Chats tab's destination and the page in its own, sharing their bounds
 * as one destination comes and the other goes. Each value is the key of its own transform.
 */
internal enum class HeaderPage { CatchUp, Mentions, Drafts, Unanswered }

/** The header button's side of [page]'s container transform: its round corners, the page's square ones. */
@Composable
internal fun Modifier.headerButtonTransform(page: HeaderPage): Modifier =
    containerTransform(page, shape = CircleShape, counterpartShape = FullBleedShape)

/** [page]'s own side: a whole screen, laid out once at its size and revealed as it grows, as search is. */
@Composable
internal fun Modifier.headerPageTransform(page: HeaderPage): Modifier =
    containerTransform(page, shape = FullBleedShape, counterpartShape = CircleShape, fixedLayout = true)
