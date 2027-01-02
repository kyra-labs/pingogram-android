package dev.kyralabs.pingogram.feature.chat.ui.effect

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import dev.kyralabs.pingogram.core.ui.haptics.LocalAppHaptics
import dev.kyralabs.pingogram.core.ui.sticker.AnimatedStickers
import dev.kyralabs.pingogram.core.ui.sticker.LocalAnimatedStickers
import dev.kyralabs.pingogram.core.ui.sticker.StickerEffect
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.feature.chat.ui.content.fitInSquare
import kotlinx.coroutines.launch

/**
 * The [effects] that play over the conversation's messages, below its bars, whose room [clear] leaves free: each
 * centred on its emoji, [EFFECT_SCALE] times as large, following it in the draw phase. Takes no touches, and screen
 * readers hear nothing of it. The user's own effect starts with a `Confirm` haptic, their own heart with a heartbeat
 * ([beat]); the other person's are not felt.
 */
@Composable
internal fun EmojiEffectLayer(
    effects: EmojiEffects,
    clear: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val stickers = LocalAnimatedStickers.current ?: return
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .clipToBounds()
                .padding(clear)
                .onGloballyPositioned {
                    effects.places.viewport = it
                    effects.endOutOfSight()
                },
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        effects.shown.forEach { effect ->
            key(effect.id) { EffectOverEmoji(effect, effects, stickers) }
        }
    }
}

@Composable
private fun EffectOverEmoji(
    effect: EmojiEffect,
    effects: EmojiEffects,
    stickers: AnimatedStickers,
) {
    val haptics = LocalAppHaptics.current
    val scope = rememberCoroutineScope()
    val sticker = effect.sticker
    StickerEffect(
        stickers = stickers,
        fileId = sticker.file.id,
        onEnd = { effects.end(effect) },
        modifier =
            Modifier
                .wrapContentSize(AbsoluteAlignment.TopLeft, unbounded = true)
                .graphicsLayer {
                    // Out of sight until its emoji has a place: an effect that is not drawn does not start.
                    val center = effects.places.boundsOf(effect.over)?.center
                    alpha = if (center == null) 0f else 1f
                    if (center != null) {
                        translationX = center.x - size.width / 2
                        translationY = center.y - size.height / 2
                    }
                    if (effect.over.isOutgoing == MIRRORED_SIDE) scaleX = -1f
                }.size(fitInSquare(sticker.width, sticker.height, MaterialTheme.sizes.largeEmoji * EFFECT_SCALE))
                .testTag(EMOJI_EFFECT_TEST_TAG),
        over = effect.over,
        onStart = {
            effects.onStart(effect)
            if (effect.isBeatingHeart) {
                scope.launch { haptics.beat(isNewest = { effects.beating == effect }) }
            } else if (effect.isOwn) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            }
        },
    )
}

/** An effect's size, in sizes of its emoji: TDLib scales the effects' outlines by as much. */
private const val EFFECT_SCALE = 3

/** Whose messages have their effects mirrored: the user's own (true), the other person's (false) or no one's (null). */
private val MIRRORED_SIDE: Boolean? = null

/** Each effect that plays, for tests. */
internal const val EMOJI_EFFECT_TEST_TAG = "emoji_effect"
