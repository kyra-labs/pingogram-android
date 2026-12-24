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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachOption
import dev.kyralabs.pingogram.feature.chat.ui.bot.BotMenuButton
import kotlinx.collections.immutable.toImmutableList
import dev.kyralabs.pingogram.core.ui.R as UiR

// The buttons inside the composer's bar (`docs/DESIGN_SYSTEM.md` §13.5).

/**
 * The attach button after the field (§13.5): Material Symbols "add" on a 40 dp tonal circle (`secondaryContainer`,
 * owner decision 2026-12-24) in a 48 dp touch target, its shape morphing while pressed. It opens the attach menu
 * ([onAttach]).
 */
@Composable
internal fun AttachButton(onAttach: () -> Unit) {
    FilledTonalIconButton(onClick = onAttach, shapes = IconButtonDefaults.shapes()) {
        Icon(painter = painterResource(UiR.drawable.ic_add), contentDescription = stringResource(R.string.attach))
    }
}

/**
 * The buttons after the field (owner decision 2026-12-04): a bot's keyboard toggle ([keyboardToggle]) while it has
 * one, the bot button where the chat's bots offer commands or a menu, both without a container, then, where the chat
 * takes attachments, the attach button; beside the bot button it gives way while the field holds text ([canSend]), so
 * the field keeps its width.
 */
@Composable
internal fun PillTrailingButtons(
    composer: ComposerUiState.Available,
    canSend: State<Boolean>,
    onAttach: () -> Unit,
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
                AttachButton(onAttach)
            }

            else -> {
                Appearing(visible = !canSend.value) { AttachButton(onAttach) }
            }
        }
    }
}

/** This composer without the camera among its attach options, unless the device has a camera ([hasCamera]). */
internal fun ComposerUiState.withoutCameraUnless(hasCamera: Boolean): ComposerUiState =
    if (hasCamera || this !is ComposerUiState.Available || AttachOption.Camera !in attachOptions) {
        this
    } else {
        copy(attachOptions = attachOptions.filter { it != AttachOption.Camera }.toImmutableList())
    }
