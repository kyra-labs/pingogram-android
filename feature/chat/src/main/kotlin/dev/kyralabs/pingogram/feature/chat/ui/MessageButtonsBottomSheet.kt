package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkInteractionListener
import dev.kyralabs.pingogram.core.ui.component.PingogramBottomSheet
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.preview.BotButtonsPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyHiding
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch

/**
 * The list of [bubble]'s links and buttons ([MessageButtonsBottomSheet], [ownActions]) while [isOpen], which its "All
 * buttons" action sets; without those the privacy screen holds back while it hides the message ([hiding]).
 */
@Composable
internal fun MessageButtonsHost(
    isOpen: MutableState<Boolean>,
    bubble: ChatItem.Bubble,
    hiding: PrivacyHiding,
    onLinkClick: LinkInteractionListener,
    onEvent: (ChatEvent) -> Unit,
) {
    if (!isOpen.value) return
    val resources = LocalResources.current
    val buttons =
        remember(resources, bubble, hiding, onLinkClick, onEvent) {
            ownActions(resources, bubble, hiding, onLinkClick, onEvent).toImmutableList()
        }
    MessageButtonsBottomSheet(buttons, onDismiss = { isOpen.value = false })
}

/**
 * Every button of a message with more than screen readers get as its custom actions (`docs/DESIGN_SYSTEM.md` §9): a
 * [PingogramBottomSheet] with "All buttons" in `titleLargeEmphasized` over the [buttons] in the message's order, each a
 * list item named as its custom action. Choosing one hides the sheet on its spring, then does what it says;
 * dragging it down, the scrim and back close it ([onDismiss]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MessageButtonsBottomSheet(
    buttons: ImmutableList<CustomAccessibilityAction>,
    onDismiss: () -> Unit,
) {
    val sheetState =
        rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    PingogramBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        MessageButtonsContent(
            buttons = buttons,
            onChoose = { button ->
                scope.launch { sheetState.hide() }.invokeOnCompletion {
                    onDismiss()
                    button.action()
                }
            },
        )
    }
}

/** The title and the buttons, which scroll. */
@Composable
internal fun MessageButtonsContent(
    buttons: ImmutableList<CustomAccessibilityAction>,
    onChoose: (CustomAccessibilityAction) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val insets = sheetRowInsets()
    Column(Modifier.padding(bottom = spacing.large)) {
        Text(
            text = stringResource(R.string.message_all_buttons),
            style = MaterialTheme.typography.titleLargeEmphasized,
            modifier =
                Modifier
                    .padding(horizontal = spacing.large, vertical = spacing.small)
                    .semantics { heading() },
        )
        LazyColumn(Modifier.testTag(MESSAGE_BUTTONS_TAG)) {
            // A button is its place in the message: two can have the same text.
            itemsIndexed(buttons, key = { index, _ -> index }) { _, button ->
                ListItem(
                    onClick = { onChoose(button) },
                    modifier = Modifier.padding(insets),
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    contentPadding = insetContentPadding(insets),
                ) {
                    Text(text = button.label, style = MaterialTheme.typography.bodyLarge.userContent)
                }
            }
        }
    }
}

/** The sheet's buttons, for UI tests. */
internal const val MESSAGE_BUTTONS_TAG = "message_buttons"

@PingogramPreviews
@Composable
private fun MessageButtonsPreview() {
    PingogramPreview { MessageButtonsContent(BotButtonsPreviewData.manyButtons, onChoose = {}) }
}
