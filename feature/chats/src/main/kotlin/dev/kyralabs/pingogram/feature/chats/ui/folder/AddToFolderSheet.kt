package dev.kyralabs.pingogram.feature.chats.ui.folder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import dev.kyralabs.pingogram.core.ui.component.CategoryIconBadge
import dev.kyralabs.pingogram.core.ui.component.PingogramBottomSheet
import dev.kyralabs.pingogram.core.ui.component.folderIconDrawable
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.CategoryColors
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.ui.insetContentPadding
import dev.kyralabs.pingogram.feature.chats.ui.listItemColors
import dev.kyralabs.pingogram.feature.chats.ui.rowInsets
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * "Add to folder" (`docs/DESIGN_SYSTEM.md` §6): the user's folders in a sheet, each its symbol in a tonal circle and
 * its name; a tap adds the selected chats. A folder that holds them all is checked and says so, a full one says that it
 * is full, and neither can be tapped.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddToFolderSheet(
    choices: ImmutableList<FolderChoice>,
    onEvent: (AddToFolderEvent) -> Unit,
) {
    PingogramBottomSheet(onDismissRequest = { onEvent(AddToFolderEvent.Close) }) {
        AddToFolderContent(choices, onEvent)
    }
}

/** What [AddToFolderSheet] holds, apart so tests and previews draw it without the sheet's window. */
@Composable
internal fun AddToFolderContent(
    choices: ImmutableList<FolderChoice>,
    onEvent: (AddToFolderEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = spacing.large),
        verticalArrangement = Arrangement.spacedBy(spacing.medium),
    ) {
        Text(
            text = stringResource(R.string.chat_list_action_add_to_folder),
            modifier = Modifier.padding(horizontal = spacing.large).semantics { heading() },
            style = MaterialTheme.typography.titleLargeEmphasized,
        )
        Column {
            choices.forEach { folder ->
                key(folder.id) { FolderRow(folder) { onEvent(AddToFolderEvent.Choose(folder.id)) } }
            }
        }
    }
}

/**
 * A folder: Material's toggleable list item, a checkbox to screen readers, checked while it holds the chats. It takes
 * a tap only while it has room; a full one fades as Material's disabled rows do. The list item moves its shape and its
 * colors on the theme's springs by itself.
 */
@Composable
private fun FolderRow(
    folder: FolderChoice,
    onChoose: () -> Unit,
) {
    val done = folder.room == FolderRoom.Done
    val insets = rowInsets()
    ListItem(
        checked = done,
        onCheckedChange = { onChoose() },
        modifier = Modifier.padding(insets),
        enabled = folder.room == FolderRoom.Open,
        leadingContent = {
            CategoryIconBadge(
                icon = painterResource(folderIconDrawable(folder.iconName)),
                colors = badgeColors(done),
                enabled = folder.room != FolderRoom.Full,
            )
        },
        trailingContent =
            if (done) {
                { Icon(painterResource(UiR.drawable.ic_check), contentDescription = null) }
            } else {
                null
            },
        supportingContent = folder.room.note?.let { { Text(stringResource(it)) } },
        colors = folderRowColors(done),
        contentPadding = insetContentPadding(insets),
    ) {
        Text(
            text = folder.title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = LocalTextStyle.current.userContent,
        )
    }
}

/** What a folder that takes no tap says under its name. */
private val FolderRoom.note: Int?
    get() =
        when (this) {
            FolderRoom.Open -> null
            FolderRoom.Done -> R.string.chat_list_folder_done
            FolderRoom.Full -> R.string.chat_list_folder_full
        }

/** The symbol's circle, which stands out from a checked row's `secondaryContainer`. */
@Composable
private fun badgeColors(done: Boolean): CategoryColors {
    val colors = MaterialTheme.colorScheme
    return if (done) {
        CategoryColors(colors.primary, colors.onPrimary)
    } else {
        CategoryColors(colors.secondaryContainer, colors.onSecondaryContainer)
    }
}

/** The chat rows' colors. A [done] folder takes no tap, but keeps its checked colors: it is done, not unavailable. */
@Composable
private fun folderRowColors(done: Boolean): ListItemColors {
    val colors = listItemColors(selected = done)
    return if (done) {
        colors.copy(
            disabledContainerColor = colors.selectedContainerColor,
            disabledContentColor = colors.selectedContentColor,
            disabledLeadingContentColor = colors.selectedLeadingContentColor,
            disabledTrailingContentColor = colors.selectedTrailingContentColor,
            disabledSupportingContentColor = colors.selectedSupportingContentColor,
        )
    } else {
        colors.copy(disabledContainerColor = colors.containerColor)
    }
}

/** The sheet's folders as previews and goldens show them. */
internal object AddToFolderPreviewData {
    val folders =
        persistentListOf(
            FolderChoice(1, "Work", "Work", FolderRoom.Open),
            FolderChoice(2, "Family", "Home", FolderRoom.Done),
            FolderChoice(3, "Travel", "Travel", FolderRoom.Open),
            FolderChoice(4, "News", "Channels", FolderRoom.Full),
        )
}

internal class AddToFolderPreviewStates : PreviewParameterProvider<ImmutableList<FolderChoice>> {
    override val values =
        sequenceOf(AddToFolderPreviewData.folders, persistentListOf(AddToFolderPreviewData.folders.first()))
}

@PingogramPreviews
@Composable
private fun AddToFolderPreview(
    @PreviewParameter(AddToFolderPreviewStates::class) choices: ImmutableList<FolderChoice>,
) {
    PingogramPreview { AddToFolderContent(choices, onEvent = {}) }
}
