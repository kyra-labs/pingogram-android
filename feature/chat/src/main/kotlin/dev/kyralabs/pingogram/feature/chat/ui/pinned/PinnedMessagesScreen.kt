package dev.kyralabs.pingogram.feature.chat.ui.pinned

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import dev.kyralabs.pingogram.core.domain.model.ChatHeaderStyle
import dev.kyralabs.pingogram.core.ui.component.DelayedLoadingIndicator
import dev.kyralabs.pingogram.core.ui.component.EmptyState
import dev.kyralabs.pingogram.core.ui.component.rememberScrollingListState
import dev.kyralabs.pingogram.core.ui.illustration.Illustrations
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.errorText
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ChatTransfers
import dev.kyralabs.pingogram.feature.chat.ui.search.ChatSearchTopBar
import dev.kyralabs.pingogram.feature.chat.ui.titleHeight
import dev.kyralabs.pingogram.feature.chat.ui.wallpaper.ConversationBackdropBox
import dev.kyralabs.pingogram.feature.chat.ui.wallpaper.ConversationBarSlot
import dev.kyralabs.pingogram.feature.chat.ui.wallpaper.ConversationSheet
import kotlinx.collections.immutable.persistentListOf
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The pinned messages page (`docs/DESIGN_SYSTEM.md` §13.5 "Pinned messages page") laid out as the conversation: the
 * conversation's compact top bar ("Pinned messages" over Telegram's count, back, and "More options" with the search and
 * "Unpin all" where the user may unpin), which the search bar replaces while searching; below it, on the
 * conversation's sheet with its rounded corners, [PinnedPageList] from the bottom up, opening at the newest pin, or a
 * loading indicator once loading takes a moment, the empty state, or an error with "Try again".
 */
@Composable
internal fun PinnedMessagesScreen(
    state: PinnedPageUiState,
    onEvent: (PinnedPageEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    transfers: ChatTransfers = ChatTransfers.None,
    listState: LazyListState = rememberScrollingListState(),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val query = rememberTextFieldState(state.query)
    LaunchedEffect(query) { snapshotFlow { query.text.toString() }.collect { onEvent(PinnedPageEvent.Search(it)) } }
    // Over a Telegram wallpaper the wallpaper fills the window, blurred behind the top bar, as in the conversation.
    ConversationBackdropBox(modifier) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = { ConversationBarSlot { barColor -> PinnedTopBar(state, query, onEvent, onBack, barColor) } },
            // The sheet paints the bar's container around itself (ContentSheet), as the conversation's does.
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { innerPadding ->
            ConversationSheet(innerPadding, Modifier.consumeWindowInsets(innerPadding)) { padding ->
                PinnedBody(state, onEvent, transfers, listState, padding)
            }
        }
    }
}

/** The conversation's compact top bar with the page's title and count, or the search bar in its place. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PinnedTopBar(
    state: PinnedPageUiState,
    query: TextFieldState,
    onEvent: (PinnedPageEvent) -> Unit,
    onBack: () -> Unit,
    barColor: Color,
) {
    val height = titleHeight(ChatHeaderStyle.Compact)
    if (state.searching) {
        ChatSearchTopBar(
            query = query,
            height = height,
            onClose = {
                query.edit { replace(0, length, "") }
                onEvent(PinnedPageEvent.CloseSearch)
            },
        )
        return
    }
    TopAppBar(
        title = { PinnedTitle(state.total) },
        navigationIcon = {
            IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                Icon(painterResource(UiR.drawable.ic_arrow_back), stringResource(R.string.pinned_back))
            }
        },
        actions = { MoreMenu(canUnpinAll = state.canUnpin && state.total > 0, onEvent) },
        expandedHeight = height,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = barColor, scrolledContainerColor = barColor),
        // As the conversation's: back and More's 40 dp containers on the window margin (docs/DESIGN_SYSTEM.md §7).
        contentPadding = PaddingValues(horizontal = MaterialTheme.spacing.small),
    )
}

/** "Pinned messages" over "23 messages", Telegram's count, as the conversation's name over its status; one heading. */
@Composable
private fun PinnedTitle(total: Int) {
    Column(Modifier.semantics(mergeDescendants = true) { heading() }) {
        Text(
            text = stringResource(R.string.pinned_page_title),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleMediumEmphasized,
        )
        if (total > 0) {
            Text(
                text = pluralStringResource(R.plurals.pinned_page_count, total, total),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** "More options": an expressive menu with "Search pinned messages" and, where the user may, "Unpin all". */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MoreMenu(
    canUnpinAll: Boolean,
    onEvent: (PinnedPageEvent) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, shapes = IconButtonDefaults.shapes()) {
            Icon(painterResource(UiR.drawable.ic_more_vert), stringResource(R.string.pinned_more))
        }
        DropdownMenuPopup(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.pinned_search)) },
                onClick = {
                    open = false
                    onEvent(PinnedPageEvent.OpenSearch)
                },
                leadingIcon = { Icon(painterResource(UiR.drawable.ic_search), contentDescription = null) },
            )
            if (canUnpinAll) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.pinned_unpin_all)) },
                    onClick = {
                        open = false
                        onEvent(PinnedPageEvent.UnpinAll)
                    },
                    leadingIcon = { Icon(painterResource(UiR.drawable.ic_keep_off), contentDescription = null) },
                )
            }
        }
    }
}

/** The list with the content's pins, or with its state in their place. */
@Composable
private fun PinnedBody(
    state: PinnedPageUiState,
    onEvent: (PinnedPageEvent) -> Unit,
    transfers: ChatTransfers,
    listState: LazyListState,
    contentPadding: PaddingValues,
) {
    val content = state.content
    val items = (content as? PinnedPageContent.Content)?.items ?: persistentListOf()
    val states: (LazyListScope.() -> Unit)? =
        when (content) {
            is PinnedPageContent.Content -> {
                null
            }

            else -> {
                { item(key = "state", contentType = "state") { PinnedState(content, onEvent) } }
            }
        }
    PinnedPageList(state, items, listState, contentPadding, onEvent, transfers, states)
}

/** Loading after a moment, the empty states, or the error with "Try again", in the rest of the viewport. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LazyItemScope.PinnedState(
    content: PinnedPageContent,
    onEvent: (PinnedPageEvent) -> Unit,
) {
    val modifier = Modifier.fillMaxWidth().fillParentMaxHeight(STATE_HEIGHT)
    when (content) {
        PinnedPageContent.Loading -> {
            Box(modifier, contentAlignment = Alignment.Center) { DelayedLoadingIndicator() }
        }

        is PinnedPageContent.Empty -> {
            val filtered = content.filtered
            EmptyState(
                scene = Illustrations.s03,
                title = stringResource(if (filtered) R.string.pinned_none_found_title else R.string.pinned_empty_title),
                body = stringResource(if (filtered) R.string.pinned_none_found_body else R.string.pinned_empty_body),
                modifier = modifier,
            )
        }

        is PinnedPageContent.Error -> {
            EmptyState(
                scene = Illustrations.s06,
                title = stringResource(R.string.pinned_error_title),
                body = errorText(content.error),
                modifier = modifier,
                action = {
                    Button(onClick = { onEvent(PinnedPageEvent.Retry) }, shapes = ButtonDefaults.shapes()) {
                        Text(
                            stringResource(R.string.scheduled_retry),
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                },
            )
        }

        is PinnedPageContent.Content -> {}
    }
}

/** The share of the viewport the states take. */
private const val STATE_HEIGHT = 1f

@PingogramPreviews
@Composable
private fun PinnedMessagesScreenPreview(
    @PreviewParameter(PinnedPagePreviewStates::class) state: PinnedPageUiState,
) {
    PingogramPreview { PinnedMessagesScreen(state = state, onEvent = {}, onBack = {}) }
}
