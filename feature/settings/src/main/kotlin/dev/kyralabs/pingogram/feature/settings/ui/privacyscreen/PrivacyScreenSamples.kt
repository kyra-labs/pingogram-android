package dev.kyralabs.pingogram.feature.settings.ui.privacyscreen

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.ui.privacy.privacyCoverFor
import dev.kyralabs.pingogram.core.ui.privacy.privacyCovered
import dev.kyralabs.pingogram.core.ui.sticker.LocalAnimatedStickers
import dev.kyralabs.pingogram.core.ui.sticker.playEffects
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.chatStyle
import dev.kyralabs.pingogram.core.ui.theme.pingogramColors
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.transition.isReducedMotion
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.demo.DemoFrame

/**
 * What the privacy screen does, on two sample messages, never the user's (`docs/DESIGN_SYSTEM.md` §13.10 "Demos"):
 * while [covered] their text is covered as in a conversation, a tap on one shows it and another covers it again,
 * without changing the setting. The cover fades once on the effects spring, at once with reduced motion and while
 * power saving holds stickers still, and is read in the draw phase. Screen readers skip the samples.
 */
@Composable
internal fun PrivacyScreenSamples(
    covered: Boolean,
    modifier: Modifier = Modifier,
) {
    // Turning the setting off and on again covers both anew, as a conversation's messages are.
    // As every demo: nothing fades with animations off or while power saving holds stickers still.
    val fades = LocalAnimatedStickers.current?.playEffects() ?: !isReducedMotion()
    var shown by remember(covered) { mutableStateOf(emptySet<Int>()) }
    DemoFrame(modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(MaterialTheme.spacing.medium),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
        ) {
            SampleTexts.forEachIndexed { index, text ->
                SampleMessage(
                    text = stringResource(text),
                    outgoing = index == SampleTexts.lastIndex,
                    cover = SampleCover(covered, hidden = covered && index !in shown, fades = fades),
                    onTap = { shown = if (index in shown) shown - index else shown + index },
                )
            }
        }
    }
}

/** Whether a sample can be [covered] at all, is [hidden] now, and [fades] to a change or shows it at once. */
@Immutable
private data class SampleCover(
    val covered: Boolean,
    val hidden: Boolean,
    val fades: Boolean,
)

/** One sample bubble in the conversation's colors and shape, the user's own at the end edge. */
@Composable
private fun SampleMessage(
    text: String,
    outgoing: Boolean,
    cover: SampleCover,
    onTap: () -> Unit,
) {
    val style = MaterialTheme.chatStyle
    val colors = with(MaterialTheme.pingogramColors) { if (outgoing) outgoingBubble else incomingBubble }
    val shape = style.bubbleShapes.of(outgoing, joinsPrevious = false, joinsNext = false)
    Box(Modifier.fillMaxWidth(), contentAlignment = if (outgoing) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(
            Modifier
                .widthIn(max = MaterialTheme.sizes.bubbleMaxWidth)
                .clip(shape)
                .drawWithContent {
                    drawRect(colors.container)
                    drawContent()
                }.clickable(enabled = cover.covered, onClick = onTap)
                .padding(horizontal = MaterialTheme.spacing.medium, vertical = MaterialTheme.spacing.small),
        ) {
            Text(
                text = text,
                modifier = Modifier.sampleCover(cover),
                color = colors.content,
                // Sample messages are what people write: they take their own direction, as in the conversation.
                style = style.messageText.userContent,
            )
        }
    }
}

/** Covers a sample's text as a conversation covers a message's ([privacyCovered]), as much as its fade has reached. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Modifier.sampleCover(cover: SampleCover): Modifier {
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val amount =
        animateFloatAsState(
            targetValue = if (cover.hidden) 1f else 0f,
            animationSpec = if (cover.fades) effects else snap(),
            label = "sampleCover",
        )
    return privacyCovered(privacyCoverFor(MaterialTheme.chatStyle.messageText)) { amount.value }
}

private val SampleTexts = listOf(R.string.settings_chat_sample_first, R.string.settings_chat_sample_reply)
