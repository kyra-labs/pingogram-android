package dev.kyralabs.pingogram.feature.settings.ui.foldertabs

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.domain.repository.ChatListSettings
import dev.kyralabs.pingogram.core.domain.repository.FolderTabStyle
import dev.kyralabs.pingogram.core.ui.component.DelayedLoadingIndicator
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.errorMessage
import dev.kyralabs.pingogram.core.ui.text.isDebuggable
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.ChoiceRow
import dev.kyralabs.pingogram.feature.settings.ui.SettingsGroup
import dev.kyralabs.pingogram.feature.settings.ui.SettingsGroupScope
import dev.kyralabs.pingogram.feature.settings.ui.SettingsPageScaffold
import dev.kyralabs.pingogram.feature.settings.ui.SettingsSegment
import dev.kyralabs.pingogram.feature.settings.ui.SwitchItem
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch

/** The Folder tabs page: hoists [FolderTabsViewModel] and shows in snackbars what could not be saved. */
@Composable
internal fun FolderTabsRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: FolderTabsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val showErrorDetails = isDebuggable()
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                // Snackbars queue up; later effects must not wait for them.
                is FolderTabsEffect.ShowError -> {
                    launch { snackbarHostState.showSnackbar(errorMessage(resources, effect.error, showErrorDetails)) }
                }
            }
        }
    }
    FolderTabsScreen(state, viewModel::onEvent, onBack, modifier, snackbarHostState)
}

/**
 * Settings → Chat folders → Folder tabs (owner decision 2026-12-28): a drawing of the chat list that follows every
 * option ([FolderTabsSample]) above what each tab shows, then whether the tabs end in "Edit folders", sit at the
 * bottom, and show their unread counts (`REQUIREMENTS.md` FR-X10), with or without muted chats.
 */
@Composable
internal fun FolderTabsScreen(
    state: FolderTabsUiState,
    onEvent: (FolderTabsEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    SettingsPageScaffold(
        title = stringResource(R.string.settings_folder_tabs),
        onBack = onBack,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    ) {
        when (state) {
            FolderTabsUiState.Loading -> {
                val loading = stringResource(R.string.settings_appearance_loading)
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    DelayedLoadingIndicator(Modifier.semantics { contentDescription = loading })
                }
            }

            is FolderTabsUiState.Content -> {
                SettingsGroup {
                    styleItem(state, onEvent)
                    switchItems(state.settings, onEvent)
                }
            }
        }
    }
}

/** The drawing, and below it what each tab shows: its name, its icon and name, or its icon alone. */
private fun SettingsGroupScope.styleItem(
    state: FolderTabsUiState.Content,
    onEvent: (FolderTabsEvent) -> Unit,
) = item(key = STYLE) { shapes ->
    SettingsSegment(shapes) {
        val margin = MaterialTheme.spacing.large
        FolderTabsSample(state.sample, Modifier.padding(start = margin, top = margin, end = margin))
        ChoiceRow(
            options = FolderTabStyles,
            selected = state.settings.folderTabStyle,
            label = { stringResource(it.labelRes()) },
            onSelect = { onEvent(FolderTabsEvent.SetStyle(it)) },
            contentPadding = PaddingValues(MaterialTheme.spacing.large),
        )
    }
}

private fun SettingsGroupScope.switchItems(
    tabs: ChatListSettings,
    onEvent: (FolderTabsEvent) -> Unit,
) {
    switch(
        EDIT_BUTTON,
        R.string.settings_edit_folders_button,
        R.string.settings_edit_folders_button_summary,
        tabs.showEditFoldersButton,
    ) { onEvent(FolderTabsEvent.SetShowEditButton(it)) }
    switch(
        AT_BOTTOM,
        R.string.settings_folder_tabs_at_bottom,
        R.string.settings_folder_tabs_at_bottom_summary,
        tabs.folderTabsAtBottom,
    ) { onEvent(FolderTabsEvent.SetAtBottom(it)) }
    switch(
        COUNTERS,
        R.string.settings_folder_tab_counters,
        R.string.settings_folder_tab_counters_summary,
        tabs.showFolderTabCounters,
    ) { onEvent(FolderTabsEvent.SetShowCounters(it)) }
    if (tabs.showFolderTabCounters) {
        switch(
            COUNTERS_MUTED,
            R.string.settings_folder_tab_counters_include_muted,
            R.string.settings_folder_tab_counters_include_muted_summary,
            tabs.folderTabCountersIncludeMuted,
        ) { onEvent(FolderTabsEvent.SetCountersIncludeMuted(it)) }
    }
}

private fun SettingsGroupScope.switch(
    key: String,
    title: Int,
    summary: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) = item(key = key) { shapes ->
    SwitchItem(
        title = stringResource(title),
        summary = stringResource(summary),
        checked = checked,
        shapes = shapes,
        onCheckedChange = onCheckedChange,
    )
}

private val FolderTabStyles = FolderTabStyle.entries.toImmutableList()

/** The name of a folder tab style, on its button and as the Chat folders page's summary of this page. */
internal fun FolderTabStyle.labelRes(): Int =
    when (this) {
        FolderTabStyle.Text -> R.string.settings_folder_tabs_text
        FolderTabStyle.IconAndText -> R.string.settings_folder_tabs_icon_and_text
        FolderTabStyle.Icon -> R.string.settings_folder_tabs_icon
    }

private const val STYLE = "tabStyle"
private const val EDIT_BUTTON = "editFoldersButton"
private const val AT_BOTTOM = "folderTabsAtBottom"
private const val COUNTERS = "folderTabCounters"
private const val COUNTERS_MUTED = "folderTabCountersIncludeMuted"

private val PreviewFolders = persistentListOf(SampleFolder("Work", "Work"), SampleFolder("Family", "Favorite"))

@PingogramPreviews
@Composable
private fun FolderTabsScreenPreview() {
    PingogramPreview {
        FolderTabsScreen(FolderTabsUiState.Content(ChatListSettings(), PreviewFolders), onEvent = {}, onBack = {})
    }
}

/** Icons alone, the tabs at the bottom, no counters and no folders of the user's own. */
@PingogramPreviews
@Composable
private fun FolderTabsScreenBottomIconsPreview() {
    val settings =
        ChatListSettings(
            folderTabStyle = FolderTabStyle.Icon,
            folderTabsAtBottom = true,
            showFolderTabCounters = false,
            showEditFoldersButton = false,
        )
    PingogramPreview { FolderTabsScreen(FolderTabsUiState.Content(settings), onEvent = {}, onBack = {}) }
}

@PingogramPreviews
@Composable
private fun FolderTabsScreenLoadingPreview() {
    PingogramPreview { FolderTabsScreen(FolderTabsUiState.Loading, onEvent = {}, onBack = {}) }
}
