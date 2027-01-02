package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicatorDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import dev.kyralabs.pingogram.core.domain.model.ProfilePhoto
import dev.kyralabs.pingogram.core.domain.usecase.OfferedChats
import dev.kyralabs.pingogram.core.ui.component.Avatar
import dev.kyralabs.pingogram.core.ui.component.DelayedLoadingIndicator
import dev.kyralabs.pingogram.core.ui.component.ItemMotion
import dev.kyralabs.pingogram.core.ui.component.LoadMoreEffect
import dev.kyralabs.pingogram.core.ui.component.StateCrossfade
import dev.kyralabs.pingogram.core.ui.component.animateItem
import dev.kyralabs.pingogram.core.ui.component.performToggle
import dev.kyralabs.pingogram.core.ui.component.rememberItemMotion
import dev.kyralabs.pingogram.core.ui.haptics.LocalAppHaptics
import dev.kyralabs.pingogram.core.ui.text.errorText
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.R
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.drop
import dev.kyralabs.pingogram.core.ui.R as UiR

// The parts of the sheets that pick chats or people (a folder's chats, a privacy setting's exceptions): a title, the
// search bar's field, headers, toggleable rows with avatars, and "Done".

/**
 * A picker's list, which asks for the next page of its chats ([onLoadMore]) as its end comes near. Its [content] gets
 * the motion of the items that come, move and go.
 */
@Composable
internal fun PickerList(
    load: OfferedChats.Load,
    onLoadMore: () -> Unit,
    content: LazyListScope.(ItemMotion) -> Unit,
) {
    val state = rememberLazyListState()
    val motion = rememberItemMotion()
    LoadMoreEffect(state, enabled = !load.isSearch, pages = load.pages, onLoadMore = onLoadMore)
    LazyColumn(Modifier.fillMaxWidth(), state) { content(motion) }
}

/**
 * A picker's [chats], each in its [row], and while there are none what takes their place ([PickerStatus]). They fade in
 * as a page loads, slide as a search leaves fewer, and fade out, on [motion]'s springs.
 */
internal fun <T : Any> LazyListScope.pickerChats(
    chats: ImmutableList<T>,
    load: OfferedChats.Load,
    motion: ItemMotion,
    key: (T) -> Any,
    row: @Composable (chat: T, modifier: Modifier) -> Unit,
) {
    if (chats.isEmpty()) item(key = STATUS) { PickerStatus(load, Modifier.animateItem(this, motion)) }
    items(chats, key) { chat -> row(chat, Modifier.animateItem(this, motion)) }
}

/** Why a picker shows no chats: they load, loading or the search failed, or there are none; one fades into another. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PickerStatus(
    load: OfferedChats.Load,
    modifier: Modifier = Modifier,
) {
    val isLoading = load.isLoading || (!load.isSearch && load.pages == 0)
    val noResults = stringResource(R.string.settings_chat_folder_picker_no_results)
    val message = load.error?.let { errorText(it) } ?: noResults.takeUnless { isLoading }
    StateCrossfade(message, modifier.fillMaxWidth()) { shown ->
        if (shown == null) {
            val loading = stringResource(R.string.settings_chat_folder_picker_loading)
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = LoadingIndicatorDefaults.ContainerHeight)
                    .semantics { contentDescription = loading },
                contentAlignment = Alignment.Center,
            ) { DelayedLoadingIndicator() }
        } else {
            Text(
                text = shown,
                modifier = Modifier.padding(horizontal = MaterialTheme.spacing.large),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** A picker's title in `titleLargeEmphasized`, a heading for screen readers. */
@Composable
internal fun PickerTitle(text: String) {
    Text(
        text = text,
        modifier =
            Modifier
                .padding(horizontal = MaterialTheme.spacing.large)
                .padding(bottom = MaterialTheme.spacing.medium)
                .semantics { heading() },
        style = MaterialTheme.typography.titleLargeEmphasized,
    )
}

/** "Done" ([label]) at the end, which closes the picker with what was picked. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PickerDone(
    label: String,
    modifier: Modifier = Modifier,
    onDone: () -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(MaterialTheme.spacing.large),
        horizontalArrangement = Arrangement.End,
    ) {
        Button(onClick = onDone, shapes = ButtonDefaults.shapes()) {
            Text(label, style = MaterialTheme.typography.labelLargeEmphasized)
        }
    }
}

/**
 * The search bar's input field on its container, with [placeholder] and a clear button while there is text, inset
 * [horizontalPadding] from the sides (a picker's rows' inset by default).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PickerSearchField(
    query: String,
    placeholder: String,
    horizontalPadding: Dp = MaterialTheme.spacing.large,
    onQueryChange: (String) -> Unit,
) {
    val text = rememberTextFieldState(query)
    val currentOnQueryChange by rememberUpdatedState(onQueryChange)
    LaunchedEffect(text) { snapshotFlow { text.text.toString() }.drop(1).collect { currentOnQueryChange(it) } }
    val keyboard = LocalSoftwareKeyboardController.current
    Surface(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding)
                .padding(bottom = MaterialTheme.spacing.small),
        shape = SearchBarDefaults.inputFieldShape,
        color = SearchBarDefaults.colors().containerColor,
    ) {
        SearchBarDefaults.InputField(
            textFieldState = text,
            searchBarState = rememberSearchBarState(),
            onSearch = { keyboard?.hide() },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(placeholder) },
            leadingIcon = { Icon(painterResource(UiR.drawable.ic_search), contentDescription = null) },
            trailingIcon =
                if (text.text.isNotEmpty()) {
                    {
                        IconButton(onClick = { text.clearText() }, shapes = IconButtonDefaults.shapes()) {
                            Icon(
                                painter = painterResource(UiR.drawable.ic_close),
                                contentDescription = stringResource(R.string.settings_chat_folder_picker_clear),
                            )
                        }
                    }
                } else {
                    null
                },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )
    }
}

/** A header of a picker's rows in `titleSmallEmphasized` `primary`, a heading for screen readers. */
@Composable
internal fun PickerHeader(text: String) {
    Text(
        text = text,
        modifier =
            Modifier
                .padding(horizontal = MaterialTheme.spacing.large, vertical = MaterialTheme.spacing.small)
                .semantics { heading() },
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmallEmphasized,
    )
}

/**
 * A chat or person to pick: the avatar of [id] (a check while [selected]), [title] as user content and [supporting]
 * text below it if any; the whole row toggles it.
 */
@Composable
internal fun PickerAvatarRow(
    id: Long,
    title: String,
    photo: ProfilePhoto?,
    selected: Boolean,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    onToggle: () -> Unit,
) {
    PickerRow(
        checked = selected,
        onToggle = onToggle,
        modifier = modifier,
        leadingContent = {
            Avatar(
                photo = photo,
                name = title,
                id = id,
                size = MaterialTheme.sizes.avatarRow,
                selected = selected,
                onSelection = selected,
            )
        },
        supportingContent = supporting?.let { { Text(it) } },
    ) {
        Text(title, style = LocalTextStyle.current.userContent, maxLines = 1)
    }
}

/**
 * A row to pick, inset from the sheet's sides: Material's toggleable list item, a checkbox to screen readers, with a
 * `ToggleOn` or `ToggleOff` haptic. While [checked] it is `large`, in `secondaryContainer` if [filled]. The list item
 * moves its shape on the theme's fast spatial spring and its colors on the default effects spring by itself.
 */
@Composable
internal fun PickerRow(
    checked: Boolean,
    onToggle: () -> Unit,
    leadingContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    supportingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val haptics = LocalAppHaptics.current
    ListItem(
        checked = checked,
        onCheckedChange = {
            haptics.performToggle(it)
            onToggle()
        },
        modifier = modifier.fillMaxWidth().padding(horizontal = MaterialTheme.spacing.small),
        leadingContent = leadingContent,
        supportingContent = supportingContent,
        trailingContent = trailingContent,
        colors = pickerRowColors(filled),
        content = content,
    )
}

/** The list item's colors on the sheet's own; a [filled] row's `secondaryContainer` fades in from no opacity. */
@Composable
private fun pickerRowColors(filled: Boolean): ListItemColors {
    val colors = ListItemDefaults.colors()
    val none = colors.selectedContainerColor.copy(alpha = 0f)
    return if (filled) {
        ListItemDefaults.colors(containerColor = none)
    } else {
        colors.copy(
            containerColor = none,
            selectedContainerColor = none,
            selectedContentColor = colors.contentColor,
            selectedLeadingContentColor = colors.leadingContentColor,
            selectedTrailingContentColor = colors.trailingContentColor,
        )
    }
}

private const val STATUS = "status"
