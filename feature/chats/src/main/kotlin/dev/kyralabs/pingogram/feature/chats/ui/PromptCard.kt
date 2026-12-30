package dev.kyralabs.pingogram.feature.chats.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.kyralabs.pingogram.core.ui.component.ButtonPair
import dev.kyralabs.pingogram.core.ui.component.ButtonPairLabel
import dev.kyralabs.pingogram.core.ui.component.ButtonPairPlacement
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing

/**
 * A card above the chat list that offers one thing: an [icon], the [title] (a heading) and why in [body], then
 * [notNow] and the [action] at its end. A filled card on `surfaceContainerHigh` over the list's `surface` sheet, inset
 * like the rows and as wide as they are at most.
 */
@Composable
internal fun PromptCard(
    @DrawableRes icon: Int,
    title: String,
    body: String,
    notNow: PromptAction,
    action: PromptAction,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    Card(
        modifier =
            modifier
                .widthIn(max = MaterialTheme.sizes.contentMaxWidth)
                .fillMaxWidth()
                .padding(start = spacing.small, top = spacing.small, end = spacing.small),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(start = spacing.large, top = spacing.large, end = spacing.large)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = spacing.large).semantics { heading() },
                )
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = spacing.small),
            )
        }
        ButtonPair(
            secondary = {
                TextButton(onClick = notNow.onClick, shapes = ButtonDefaults.shapes()) {
                    ButtonPairLabel(notNow.label, style = MaterialTheme.typography.labelLarge)
                }
            },
            primary = {
                Button(onClick = action.onClick, shapes = ButtonDefaults.shapes()) {
                    ButtonPairLabel(action.label, style = MaterialTheme.typography.labelLargeEmphasized)
                }
            },
            modifier = Modifier.padding(spacing.small),
            sideBySide = ButtonPairPlacement.End,
        )
    }
}

/** A button of a [PromptCard]. */
internal class PromptAction(
    val label: String,
    val onClick: () -> Unit,
)

/** Shows a [PromptCard] while [visible]: it grows in and shrinks away on the motion scheme's springs. */
@Composable
internal fun PromptVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
        exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
    ) {
        content()
    }
}
