package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Badge
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainWidth
import dev.kyralabs.pingogram.core.ui.component.fadingEdges
import dev.kyralabs.pingogram.core.ui.haptics.LocalAppHaptics
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.theme.unreadBadgeColors
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.navigation.ChatListHeaderActions
import dev.kyralabs.pingogram.feature.chats.navigation.HeaderPage
import dev.kyralabs.pingogram.feature.chats.navigation.headerButtonTransform
import dev.kyralabs.pingogram.feature.chats.navigation.opensHeaderPage
import dev.kyralabs.pingogram.feature.chats.ui.snow.SnowText
import dev.kyralabs.pingogram.feature.chats.ui.snow.keepsSnowOff
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The Chats header's shortcuts (`docs/DESIGN_SYSTEM.md` §6 "Chat list top bar", owner decision 2026-12-21): Material's
 * assist chips with their default colors under the status line (or the connection pill) and the Focus pill, in one
 * row that scrolls sideways, fading at the edges it can scroll past as the folder tabs do: the row is the chips'
 * 48 dp touch height, the chips 32 dp and `spacing.small` apart, the first lined up with the title. The row reaches
 * the bar's edges ([bleedHorizontally]), so chips scroll out under the fades rather than at the title's margin. The
 * archive while its row is hidden, Mentions & replies (always), Drafts (while a chat has one and its setting is on),
 * Unanswered, Downloads, and the proxy while one carries the connection (both from [state]). Only the chips that show
 * are composed, and each reads only its own part of [summary]; the row's height goes to [room].
 */
@Composable
internal fun HeaderShortcutChips(
    summary: () -> ChatListSummary,
    state: ChatListTopBarState,
    actions: ChatListHeaderActions?,
    room: HeaderChipsRoom,
    onOpenArchive: () -> Unit = {},
    onMarkAllMentionsRead: () -> Unit = {},
) {
    val margin = MaterialTheme.spacing.windowMarginCompact
    val scroll = rememberScrollState()
    Row(
        modifier =
            Modifier
                .onSizeChanged { room.report(it.height) }
                .bleedHorizontally(margin)
                .fadingEdges(scroll)
                .horizontalScroll(scroll)
                .padding(horizontal = margin)
                .keepsSnowOff(SnowText.Chips),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        state.hiddenArchive?.let { HiddenArchiveChip(it, onOpenArchive) }
        MentionsChip(summary, { actions?.openMentions?.invoke() }, onMarkAllMentionsRead)
        if (LocalChatSwipes.current.draftsButton) {
            PageChip(HeaderPage.Drafts, summary, onClick = { actions?.openDrafts?.invoke() })
        }
        PageChip(HeaderPage.Unanswered, summary, onClick = { actions?.openUnanswered?.invoke() })
        HeaderDownloadsChip(onClick = { actions?.openDownloads?.invoke() })
        if (state.throughProxy) ProxyChip(onClick = { actions?.openProxies?.invoke() })
    }
}

/**
 * Lays this out [by] wider on each side than the room it is given, reaching past the title's margin to the bar's
 * edges, while taking only that room in its parent.
 */
private fun Modifier.bleedHorizontally(by: Dp): Modifier =
    layout { measurable, constraints ->
        val bleed = by.roundToPx()
        val wider =
            if (constraints.hasBoundedWidth) {
                constraints.copy(
                    minWidth = constraints.minWidth + 2 * bleed,
                    maxWidth =
                        constraints.maxWidth + 2 * bleed,
                )
            } else {
                constraints
            }
        val placeable = measurable.measure(wider)
        layout(constraints.constrainWidth(placeable.width - 2 * bleed), placeable.height) {
            placeable.placeRelative(-bleed, 0)
        }
    }

/**
 * A header button's touch height around the button itself, so what [page] grows out of ([headerButtonTransform]) is the
 * button as it is drawn, and not the room its touches take. [button] gets the modifier the button draws with, and no
 * touch height of its own; touches reach it over the whole of this one's, as Compose widens them.
 */
@Composable
internal fun HeaderButton(
    page: HeaderPage?,
    button: @Composable (Modifier) -> Unit,
) {
    Box(Modifier.minimumInteractiveComponentSize(), contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            button(if (page != null) Modifier.headerButtonTransform(page) else Modifier)
        }
    }
}

/**
 * A shortcut of the header: an [AssistChip] with Material's default colors, [text] after its [leadingIcon] (in
 * `primary`, at the chips' icon size) and before its [trailingIcon]. Screen readers hear [description] once, as they
 * did the header buttons it replaces, with [clickLabel] for what a tap does where the text alone does not say it.
 * [page], where the chip opens one of the header's, grows out of it ([HeaderButton]).
 */
@Composable
internal fun HeaderChip(
    text: String,
    onClick: () -> Unit,
    leadingIcon: @Composable () -> Unit,
    page: HeaderPage? = null,
    description: String = text,
    clickLabel: String? = null,
    customActions: List<CustomAccessibilityAction> = emptyList(),
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    HeaderButton(page) { modifier ->
        AssistChip(
            onClick = onClick,
            label = {
                // The chip's description says it.
                Text(
                    text = text,
                    modifier = Modifier.clearAndSetSemantics {},
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            modifier =
                modifier.semantics {
                    contentDescription = description
                    if (clickLabel != null) {
                        onClick(label = clickLabel) {
                            onClick()
                            true
                        }
                    }
                    if (customActions.isNotEmpty()) this.customActions = customActions
                },
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
        )
    }
}

/** [icon] at the chips' icon size, in the chip's leading icon color. */
@Composable
private fun ChipIcon(icon: Int) {
    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
}

/**
 * The archive while its row is hidden: "Archived chats" after the archive symbol, its unread chats in a muted chat's
 * badge colors, so it doesn't compete with the unread counts (owner decision 2026-12-21). Screen readers hear
 * "Archived chats, 2 unread chats".
 */
@Composable
private fun HiddenArchiveChip(
    archive: ArchiveEntry,
    onClick: () -> Unit,
) {
    val title = stringResource(R.string.chat_list_archived_chats)
    val resources = LocalResources.current
    val count = archive.unreadCount
    HeaderChip(
        text = title,
        onClick = onClick,
        leadingIcon = { ChipIcon(UiR.drawable.ic_archive) },
        description =
            if (count > 0) {
                val unread = resources.getQuantityString(R.plurals.chat_list_a11y_unread_chats, count, count)
                resources.getString(R.string.chat_list_a11y_tab, title, unread)
            } else {
                title
            },
        trailingIcon =
            if (count > 0) {
                {
                    val (container, content) =
                        MaterialTheme.colorScheme.unreadBadgeColors(muted = true)
                    Badge(containerColor = container, contentColor = content) { Text(unreadCountText(count)) }
                }
            } else {
                null
            },
    )
}

/**
 * Mentions & replies, always there: "3 mentions" while chats have unread mentions ([summary]'s, read here alone), else
 * the page's name, after the alternate email symbol. It opens the page and grows into it ([headerButtonTransform]).
 * While mentions are unread a long press, and screen readers' custom action, mark them all as read ([onMarkAllRead]).
 * Screen readers hear "Mentions & replies, 3 chats with unread mentions".
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MentionsChip(
    summary: () -> ChatListSummary,
    onClick: () -> Unit,
    onMarkAllRead: () -> Unit,
) {
    val title = stringResource(R.string.mentions_title)
    val markAllLabel = stringResource(R.string.mentions_mark_all_as_read)
    val resources = LocalResources.current
    val count by remember(summary) { derivedStateOf { summary().mentionChats } }
    var menuOpen by remember { mutableStateOf(false) }
    val unread = count > 0
    Box(Modifier.longPressAction(if (unread) ({ menuOpen = true }) else null, LocalAppHaptics.current)) {
        HeaderChip(
            text =
                if (unread) {
                    resources.getQuantityString(
                        R.plurals.chat_list_status_mentions,
                        count,
                        count,
                    )
                } else {
                    title
                },
            onClick = opensHeaderPage(HeaderPage.Mentions, onClick),
            leadingIcon = { ChipIcon(UiR.drawable.ic_alternate_email) },
            page = HeaderPage.Mentions,
            description =
                if (unread) {
                    val chats = resources.getQuantityString(R.plurals.mentions_a11y_unread_chats, count, count)
                    resources.getString(R.string.chat_list_a11y_tab, title, chats)
                } else {
                    title
                },
            customActions =
                if (unread) {
                    listOf(
                        CustomAccessibilityAction(markAllLabel) {
                            onMarkAllRead()
                            true
                        },
                    )
                } else {
                    emptyList()
                },
        )
        DropdownMenuPopup(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 1)) {
                DropdownMenuItem(
                    onClick = {
                        menuOpen = false
                        onMarkAllRead()
                    },
                    text = { Text(markAllLabel) },
                    shape = MenuDefaults.itemShape(0, 1).shape,
                    leadingIcon = { Icon(painterResource(UiR.drawable.ic_mark_chat_read), contentDescription = null) },
                )
            }
        }
    }
}

/**
 * [page]'s chip, Drafts or Unanswered, composed only while [summary] offers the page (a chat has a draft, someone
 * waits for an answer: read here alone, so their flips recompose this chip and nothing else): its name after its
 * symbol. It opens the page, which grows out of it ([headerButtonTransform]).
 */
@Composable
private fun PageChip(
    page: HeaderPage,
    summary: () -> ChatListSummary,
    onClick: () -> Unit,
) {
    val drafts = page == HeaderPage.Drafts
    val shown by remember(summary, drafts) {
        derivedStateOf { if (drafts) summary().hasDrafts else summary().hasUnanswered }
    }
    if (!shown) return
    HeaderChip(
        text = stringResource(if (drafts) R.string.drafts_title else R.string.unanswered_title),
        onClick = opensHeaderPage(page, onClick),
        leadingIcon = { ChipIcon(if (drafts) UiR.drawable.ic_description else UiR.drawable.ic_reply) },
        page = page,
    )
}

/**
 * The proxy in use (`REQUIREMENTS.md` FR-X27): "Proxy on" after the VPN lock symbol; a tap opens the Proxy page
 * ([onClick]). Screen readers hear "Proxy on, button" and, for a double tap, "open proxy settings".
 */
@Composable
private fun ProxyChip(onClick: () -> Unit) {
    HeaderChip(
        text = stringResource(R.string.chat_list_proxy_on),
        onClick = onClick,
        leadingIcon = { ChipIcon(UiR.drawable.ic_vpn_lock) },
        clickLabel = stringResource(R.string.chat_list_proxy_open),
    )
}
