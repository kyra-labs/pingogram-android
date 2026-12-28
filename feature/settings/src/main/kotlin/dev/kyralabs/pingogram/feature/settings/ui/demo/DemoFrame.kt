package dev.kyralabs.pingogram.feature.settings.ui.demo

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics

/**
 * The piece of the app's screen a demo draws in, set off from the settings row around it: [content] on `surface`, cut
 * off at the outline. Decorative, so screen readers skip it.
 */
@Composable
internal fun DemoFrame(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    Box(
        modifier
            .clearAndSetSemantics {}
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(CardDefaults.outlinedCardBorder(), shape),
    ) { content() }
}
