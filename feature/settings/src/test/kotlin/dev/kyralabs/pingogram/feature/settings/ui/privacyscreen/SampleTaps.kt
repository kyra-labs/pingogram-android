package dev.kyralabs.pingogram.feature.settings.ui.privacyscreen

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp

/**
 * [content] without ripples. The platform draws a ripple on its own clock, which waiting for Compose does not move,
 * so a picture taken after a tap would hold it at any point of its fade.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WithoutRipple(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalRippleConfiguration provides null, content = content)

/**
 * Taps the first sample message on the Privacy screen page. The samples have no semantics, so the tap goes by
 * position: a little way into the upper bubble, under the page's master switch, titled [switchTitle].
 */
internal fun SemanticsNodeInteractionsProvider.tapFirstSample(switchTitle: String) {
    val master = onNode(hasText(switchTitle)).fetchSemanticsNode().boundsInRoot
    onNode(isRoot()).performTouchInput {
        click(Offset(master.left + INTO_SAMPLE_X.toPx(), master.bottom + INTO_SAMPLE_Y.toPx()))
    }
}

private val INTO_SAMPLE_X = 56.dp
private val INTO_SAMPLE_Y = 56.dp
