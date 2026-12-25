package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachMenuState
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachOption
import dev.kyralabs.pingogram.feature.chat.ui.bot.BotMenuButton
import kotlinx.collections.immutable.toImmutableList
import dev.kyralabs.pingogram.core.ui.R as UiR

// The buttons inside the composer's bar (`docs/DESIGN_SYSTEM.md` §13.5).

/**
 * The attach button after the field (§13.5): Material Symbols "add" on a 40 dp tonal circle (`secondaryContainer`,
 * owner decision 2026-12-24) in a 48 dp touch target, its shape morphing while pressed. It opens and closes the attach
 * [menu] in the bar, whose opening takes the place of an open [panel]. Open, it has the tonal toggle's checked colors,
 * and its plus turns into a close with the menu ([AttachMenuState.shown], read in the draw phase). Screen readers hear
 * whether it is expanded.
 */
@Composable
internal fun AttachButton(
    menu: AttachMenuState,
    panel: ComposerPanelState,
) {
    val open = {
        panel.close()
        menu.open()
    }
    val isOpen = menu.isOpen
    val colors = IconButtonDefaults.filledTonalIconToggleButtonColors()
    FilledTonalIconButton(
        onClick = { if (menu.isOpen) menu.close() else open() },
        shapes = IconButtonDefaults.shapes(),
        modifier =
            Modifier
                .focusRequester(menu.buttonFocus)
                .focusProperties { if (menu.takesFocus) canFocus = true }
                .semantics {
                    if (isOpen) {
                        collapse {
                            menu.close()
                            true
                        }
                    } else {
                        expand {
                            open()
                            true
                        }
                    }
                },
        colors =
            IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = if (isOpen) colors.checkedContainerColor else colors.containerColor,
                contentColor = if (isOpen) colors.checkedContentColor else colors.contentColor,
            ),
    ) {
        Icon(
            painter = painterResource(UiR.drawable.ic_add),
            contentDescription = stringResource(R.string.attach),
            modifier = Modifier.graphicsLayer { rotationZ = menu.shown * PLUS_TO_CLOSE_DEGREES },
        )
    }
}

/**
 * The buttons after the field (owner decision 2026-12-04): a bot's keyboard toggle ([keyboardToggle]) while it has
 * one, the bot button where the chat's bots offer commands or a menu, both without a container, then, where the chat
 * takes attachments, the attach button, which opens the attach [menu]; beside the bot button it gives way while the
 * field holds text ([canSend]), so the field keeps its width, but for an open menu, which it closes.
 */
@Composable
internal fun PillTrailingButtons(
    composer: ComposerUiState.Available,
    canSend: State<Boolean>,
    menu: AttachMenuState,
    panel: ComposerPanelState,
    onBotMenu: () -> Unit,
    keyboardToggle: (@Composable () -> Unit)?,
) {
    val bot = composer.bot
    val canAttach = composer.attachOptions.isNotEmpty()
    Row {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
            keyboardToggle?.invoke()
            bot?.let { BotMenuButton(it, onBotMenu) }
        }
        when {
            !canAttach -> {}

            bot == null -> {
                AttachButton(menu, panel)
            }

            else -> {
                Appearing(visible = !canSend.value || menu.isOpen) { AttachButton(menu, panel) }
            }
        }
    }
}

/** The turn that makes a plus a close. */
private const val PLUS_TO_CLOSE_DEGREES = 45f

/** This composer without the camera among its attach options, unless the device has a camera ([hasCamera]). */
internal fun ComposerUiState.withoutCameraUnless(hasCamera: Boolean): ComposerUiState =
    if (hasCamera || this !is ComposerUiState.Available || AttachOption.Camera !in attachOptions) {
        this
    } else {
        copy(attachOptions = attachOptions.filter { it != AttachOption.Camera }.toImmutableList())
    }
