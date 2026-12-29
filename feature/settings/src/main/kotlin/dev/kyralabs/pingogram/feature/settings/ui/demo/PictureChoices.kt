package dev.kyralabs.pingogram.feature.settings.ui.demo

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import dev.kyralabs.pingogram.core.ui.sticker.LocalAnimatedStickers
import dev.kyralabs.pingogram.core.ui.sticker.playEffects
import dev.kyralabs.pingogram.core.ui.theme.growInVertically
import dev.kyralabs.pingogram.core.ui.theme.shrinkOutVertically
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.transition.isReducedMotion
import kotlinx.collections.immutable.ImmutableList

/**
 * A setting chosen by [picture] (`docs/DESIGN_SYSTEM.md` §13.10 "Picture choices"): one for each of [choices] with its
 * name and a radio button below, beside each other over the text of the [chosen] one; or, at 200% font and where a name
 * takes more than two lines, below each other, the chosen one's text right under it. One radio group for screen readers,
 * each button read with its name and its text, so all can be compared before choosing. A [picture] is given its choice,
 * how often it was picked while things may move, so it can play once for each, and how far it is the chosen one, to be
 * read as it draws.
 */
@Composable
internal fun <T> PictureChoices(
    choices: ImmutableList<PictureChoice<T>>,
    chosen: T,
    onChoose: (T) -> Unit,
    modifier: Modifier = Modifier,
    picture: @Composable (choice: T, plays: Int, chosen: () -> Float) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val room = maxWidth - spacing.medium * (choices.size - 1)
        val lines = nameLines(choices, room / choices.size - spacing.small * 2)
        val option: @Composable (PictureChoice<T>, Modifier) -> Unit = { choice, place ->
            PictureOption(choice, choice.value == chosen, lines, { onChoose(choice.value) }, place, picture)
        }
        if (lines != null) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.large)) {
                Row(Modifier.selectableGroup(), Arrangement.spacedBy(spacing.medium)) {
                    choices.forEach { option(it, Modifier.weight(1f)) }
                }
                ChosenText(choices, chosen)
            }
        } else {
            Column(Modifier.selectableGroup(), Arrangement.spacedBy(spacing.large)) {
                choices.forEach { option(it, Modifier.fillMaxWidth()) }
            }
        }
    }
}

/** One of [PictureChoices]: its [value], its [name] and the [text] on what it does. */
@Immutable
internal class PictureChoice<T>(
    val value: T,
    @param:StringRes val name: Int,
    @param:StringRes val text: Int,
)

/** How many lines the names need at [width] each; null where the choices stand below each other instead. */
@Composable
private fun nameLines(
    choices: List<PictureChoice<*>>,
    width: Dp,
): Int? {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLargeEmphasized
    val density = LocalDensity.current
    val names = choices.map { stringResource(it.name) }
    return remember(names, style, density, width) {
        val room = with(density) { width.roundToPx() }.coerceAtLeast(0)
        val layouts = names.map { measurer.measure(it, style, constraints = Constraints(maxWidth = room)) }
        val lines = layouts.maxOf { it.lineCount }
        val breaksWord = layouts.any { it.multiParagraph.intrinsics.minIntrinsicWidth > room }
        lines.takeIf { it <= MOST_LINES && !breaksWord && density.fontScale < STACKED_FONT_SCALE }
    }
}

/**
 * One choice; picking it, also the chosen one, plays its picture, but not with animations off or saved for power. Its
 * name has room for [nameLines]; null where the choices stand below each other, each with its own text ([OwnText]).
 */
@Composable
private fun <T> PictureOption(
    choice: PictureChoice<T>,
    isChosen: Boolean,
    nameLines: Int?,
    onChoose: () -> Unit,
    modifier: Modifier = Modifier,
    picture: @Composable (choice: T, plays: Int, chosen: () -> Float) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val typography = MaterialTheme.typography
    val moves = LocalAnimatedStickers.current?.playEffects() ?: !isReducedMotion()
    var plays by remember { mutableIntStateOf(0) }
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val frame = animateFloatAsState(if (isChosen) 1f else 0f, spec, label = "PictureFrame")
    val name = stringResource(choice.name)
    val text = stringResource(choice.text)
    Column(
        modifier =
            modifier
                .clip(MaterialTheme.shapes.large)
                .selectable(selected = isChosen, role = Role.RadioButton) {
                    if (moves) plays++
                    if (!isChosen) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onChoose()
                    }
                }.padding(MaterialTheme.spacing.small),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
    ) {
        picture(choice.value, plays) { frame.value }
        // The name and the text are both descriptions, as one text would not be read beside a description.
        Text(
            text = name,
            modifier = Modifier.semantics { contentDescription = name },
            textAlign = TextAlign.Center,
            minLines = nameLines ?: 1,
            style = if (isChosen) typography.labelLargeEmphasized else typography.labelLarge,
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            RadioButton(isChosen, onClick = null, Modifier.semantics { contentDescription = text })
            if (nameLines == null) OwnText(text, isChosen)
        }
    }
}

/**
 * The [text] of a choice under its radio button, while it is [shown]: it takes room only then, so that choices below
 * each other leave no gaps. Not for screen readers, which hear it with the button.
 */
@Composable
private fun OwnText(
    text: String,
    shown: Boolean,
) {
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(shown, enter = growInVertically(motion), exit = shrinkOutVertically(motion)) {
        Text(
            text = text,
            modifier = Modifier.clearAndSetSemantics {}.padding(top = MaterialTheme.spacing.small),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/**
 * The text of the [chosen] one of [choices] beside each other, in the room of the longest, so that nothing below moves
 * as it changes. Not for screen readers, which hear it with its button.
 */
@Composable
private fun <T> ChosenText(
    choices: List<PictureChoice<T>>,
    chosen: T,
) {
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    Box(Modifier.clearAndSetSemantics {}) {
        choices.forEach { choice ->
            val shown = animateFloatAsState(if (choice.value == chosen) 1f else 0f, spec, label = "PictureText")
            Text(
                text = stringResource(choice.text),
                modifier = Modifier.graphicsLayer { alpha = shown.value },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

private const val MOST_LINES = 2

/** From this font scale on the choices stand below each other. */
private const val STACKED_FONT_SCALE = 2f
