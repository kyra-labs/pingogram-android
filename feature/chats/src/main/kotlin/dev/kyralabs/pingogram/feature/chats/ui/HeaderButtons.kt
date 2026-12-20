package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AppBarRow
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.rememberTextMeasurer
import dev.kyralabs.pingogram.core.ui.component.pageTitleStyle
import dev.kyralabs.pingogram.core.ui.component.tabHeaderActionSize
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.navigation.ChatListHeaderActions
import dev.kyralabs.pingogram.feature.chats.navigation.headerMenuTransform
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The Chats header's buttons that come and go, before search ([HeaderButton]; `docs/DESIGN_SYSTEM.md` §6 "Chat list
 * top bar"). One shows as itself, as it always did. Two or more sit in Material's [AppBarRow], which leaves the
 * collapsed title its room: those that do not fit move, the last first, into the app's menu behind "More options"
 * ([HeaderOverflowMenu]); while one there has a count, "More options" has a small badge. A page opened from the menu
 * grows out of "More options".
 */
@Composable
internal fun RowScope.HeaderButtons(
    state: ChatListTopBarState,
    summary: () -> ChatListSummary,
    actions: ChatListHeaderActions?,
    onOpenArchive: () -> Unit,
    onMarkAllMentionsRead: () -> Unit,
) {
    // Each read alone, so the header composes again only when a button comes or goes.
    val drafts by remember(summary) { derivedStateOf { summary().hasDrafts } }
    val unanswered by remember(summary) { derivedStateOf { summary().hasUnanswered } }
    val downloads = LocalHeaderDownloads.current
    val downloading by remember(downloads) { derivedStateOf { downloads() != HeaderDownloads.Hidden } }
    val shown =
        HeaderButton.shown(
            hiddenArchive = state.hiddenArchive != null,
            drafts = drafts && LocalChatSwipes.current.draftsButton,
            unanswered = unanswered,
            downloads = downloading,
            proxy = state.throughProxy,
        )
    val parts = HeaderButtonParts(state.hiddenArchive, summary, actions, onOpenArchive, onMarkAllMentionsRead)
    if (shown.size == 1) HeaderButtonContent(shown.single(), parts) else HeaderButtonsRow(shown, parts)
}

/**
 * The buttons in Material's [AppBarRow], which measures and places them `spacing.small` apart as the header's others,
 * and "More options" for those that do not fit.
 */
@Composable
private fun RowScope.HeaderButtonsRow(
    shown: List<HeaderButton>,
    parts: HeaderButtonParts,
) {
    val gap = MaterialTheme.spacing.small
    val margin = MaterialTheme.spacing.windowMarginCompact
    val button = tabHeaderActionSize()
    val title = stringResource(R.string.chat_list_title)
    val titleStyle = pageTitleStyle(expanded = false)
    val measurer = rememberTextMeasurer(cacheSize = 1)
    // How many buttons the row holds, written in the layout phase; the badge reads it in the draw phase, and the
    // semantics of the buttons and of "More options" follow it a frame later.
    val inRow = remember { mutableIntStateOf(shown.size) }
    AppBarRow(
        // Measured after search and the avatar, and leaving the collapsed title its room at the bar's start.
        Modifier.weight(1f, fill = false).layout { measurable, constraints ->
            val titleRoom = margin.roundToPx() + measurer.measure(title, titleStyle, maxLines = 1).size.width
            val maxWidth = (constraints.maxWidth - titleRoom - gap.roundToPx()).coerceAtLeast(0)
            val first = button.roundToPx()
            val next = first + gap.roundToPx()
            inRow.intValue = HeaderButton.inRow(List(shown.size) { if (it == 0) first else next }, next, maxWidth)
            val placeable = measurable.measure(constraints.copy(maxWidth = maxWidth))
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        },
        {
            MoreOptionsButton(
                inMenu = { shown.drop(inRow.intValue) },
                parts = parts,
                overflowing = inRow.intValue < shown.size,
                badged = { shown.drop(inRow.intValue).any { parts.count(it) > 0 } },
            )
        },
    ) {
        shown.forEachIndexed { index, item ->
            val spacing = if (index == 0) Modifier else Modifier.padding(start = gap)
            customItem(
                {
                    // Material composes a button in the menu here too, unplaced: screen readers find it in the menu.
                    val inMenu = if (index < inRow.intValue) Modifier else Modifier.clearAndSetSemantics {}
                    Box(spacing.then(inMenu)) { HeaderButtonContent(item, parts) }
                },
                // Never shown: "More options" opens the app's own menu ([HeaderOverflowMenu]).
                {},
            )
        }
    }
}

/** [item]'s button in the bar. */
@Composable
private fun HeaderButtonContent(
    item: HeaderButton,
    parts: HeaderButtonParts,
) {
    val open = parts.open(item)
    when (item) {
        HeaderButton.Archive -> parts.hiddenArchive?.let { HiddenArchiveButton(it, open) }
        HeaderButton.Mentions -> HeaderMentionsButton(parts.summary, open, parts.onMarkAllMentionsRead)
        HeaderButton.Drafts -> HeaderDraftsButton(parts.summary, open)
        HeaderButton.Unanswered -> HeaderUnansweredButton(parts.summary, open)
        HeaderButton.Downloads -> HeaderDownloadsButton(open)
        HeaderButton.Proxy -> HeaderProxyButton(open)
    }
}

/**
 * "More options" (⋮) after the buttons that fit, which opens the app's menu ([HeaderOverflowMenu]) of the others
 * ([inMenu]): a [TopBarAction] with a small `primary` badge while [badged] (read in the draw phase), and the side of a
 * page's container transform where the page was opened from the menu. [AppBarRow] composes it even while every button
 * fits, then neither measures nor places it, so screen readers find it only while [overflowing].
 */
@Composable
private fun MoreOptionsButton(
    inMenu: () -> List<HeaderButton>,
    parts: HeaderButtonParts,
    overflowing: Boolean,
    badged: () -> Boolean,
) {
    var expanded by remember { mutableStateOf(false) }
    // Every button fitting again (a wider window) closes the menu, which has nothing left to list.
    LaunchedEffect(overflowing) { if (!overflowing) expanded = false }
    val hidden = if (overflowing) Modifier else Modifier.clearAndSetSemantics {}
    Box(Modifier.padding(start = MaterialTheme.spacing.small).then(hidden)) {
        TopBarAction(
            label = stringResource(R.string.chat_list_more_options),
            onClick = { expanded = true },
            modifier = Modifier.headerMenuTransform(),
            badge = {
                Badge(
                    modifier = Modifier.graphicsLayer { alpha = if (badged()) 1f else 0f },
                    containerColor = MaterialTheme.colorScheme.primary,
                )
            },
        ) { Icon(painterResource(UiR.drawable.ic_more_vert), contentDescription = null) }
        HeaderOverflowMenu(expanded, inMenu, parts, onDismiss = { expanded = false })
    }
}
