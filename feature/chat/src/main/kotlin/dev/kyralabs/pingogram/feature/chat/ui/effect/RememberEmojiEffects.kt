package dev.kyralabs.pingogram.feature.chat.ui.effect

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.kyralabs.pingogram.core.ui.sticker.AnimatedStickers
import dev.kyralabs.pingogram.core.ui.sticker.LocalAnimatedStickers
import dev.kyralabs.pingogram.core.ui.sticker.playEffects
import dev.kyralabs.pingogram.core.ui.sticker.replay
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused
import dev.kyralabs.pingogram.core.ui.transition.focusedUnless

/**
 * The [EmojiEffects] of the conversation, a private chat's; null in any other. Nothing plays while messages are being
 * [selecting], animations are off or held still, the window has no focus, or a menu, sheet, dialog or another screen
 * covers the conversation. The app's lock takes the conversation, and its effects, out of the composition.
 */
@Composable
internal fun rememberEmojiEffects(selecting: Boolean): EmojiEffects? {
    val viewModel = LocalEmojiEffectViewModel.current
    val stickers = LocalAnimatedStickers.current
    if (viewModel == null || stickers == null) return null
    val isPrivate by viewModel.isPrivate.collectAsStateWithLifecycle()
    return if (isPrivate) rememberEmojiEffects(viewModel, stickers, selecting) else null
}

/** The effects [viewModel] asks for, played by [stickers], kept to what the conversation around allows. */
@Composable
private fun rememberEmojiEffects(
    viewModel: EmojiEffectViewModel,
    stickers: AnimatedStickers,
    selecting: Boolean,
): EmojiEffects {
    val scope = rememberCoroutineScope()
    val effects =
        remember(viewModel, stickers, scope) {
            EmojiEffects(viewModel.chatId, scope, viewModel::tap, stickers::replay, viewModel::onWatching)
        }
    val isEnabled = stickers.playEffects()
    val window = LocalWindowInfo.current.focusedUnless(LocalAnimationsPaused.current)
    SideEffect {
        effects.isEnabled = isEnabled
        effects.isInFront = { window.isWindowFocused }
        effects.isSelecting = selecting
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(effects, viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.taps.collect(effects::onTapByOther) }
    }
    return effects
}
