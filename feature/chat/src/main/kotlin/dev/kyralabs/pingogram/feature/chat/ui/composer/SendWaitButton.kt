package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.DpSize
import dev.kyralabs.pingogram.core.ui.component.CountdownIndicator
import dev.kyralabs.pingogram.core.ui.text.durationText
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.SendWait
import dev.kyralabs.pingogram.feature.chat.ui.rememberResendSeconds
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The composer's round button while a group's slow mode makes the user wait (`docs/DESIGN_SYSTEM.md` §6 Composer):
 * the time left as `m:ss` inside [CountdownIndicator]'s ring, in the button's disabled colors; a clock in the ring
 * where the time does not fit (a large font) or is not known yet (the user's own message is still being sent). A
 * tap explains ([onExplain]). Only [WaitFace] reads the seconds, so nothing else composes again as they count, and
 * they count only while the button shows. Screen readers hear the time left in [announcedCountdownSeconds]' steps.
 */
@Composable
internal fun SendWaitButton(
    wait: SendWait,
    onExplain: () -> Unit,
    size: DpSize,
) {
    val disabled = IconButtonDefaults.filledIconButtonColors()
    // In the steps screen readers hear, so the button composes again at most every 15 seconds.
    val spoken by rememberResendSeconds(wait.counted, spoken = true)
    val heard =
        if (wait.until == null) {
            stringResource(R.string.composer_slow_mode_sending)
        } else {
            stringResource(R.string.composer_slow_mode_wait, durationText(spoken))
        }
    FilledIconButton(
        onClick = onExplain,
        modifier =
            Modifier.size(size).testTag(SEND_WAIT_BUTTON_TEST_TAG).semantics {
                contentDescription = heard
                liveRegion = LiveRegionMode.Polite
            },
        shapes = composerActionShapes(),
        colors =
            IconButtonDefaults.filledIconButtonColors(
                containerColor = disabled.disabledContainerColor,
                contentColor = disabled.disabledContentColor,
            ),
    ) { WaitFace(wait, size) }
}

/** The ring with the time or the clock in it. */
@Composable
private fun WaitFace(
    wait: SendWait,
    size: DpSize,
) {
    val seconds by rememberResendSeconds(wait.counted)
    val style = MaterialTheme.typography.labelSmall
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val text = sendWaitText(seconds, LocalConfiguration.current.locales[0])
    // The time as long as it is now, against the room inside the ring: measured again only when its form changes.
    val shape = text.replace(DIGIT, "0")
    val fits =
        remember(style, density, size, shape) {
            val width = measurer.measure(shape, style, maxLines = 1).size.width
            with(density) { width <= (size.width * RING_ROOM).roundToPx() }
        }
    val color = LocalContentColor.current
    CountdownIndicator(
        secondsLeft = if (wait.until == null) wait.delaySeconds.toLong() else seconds,
        totalSeconds = wait.delaySeconds.toLong(),
        modifier = Modifier.size(size),
        color = color,
    ) {
        if (fits && wait.until != null) {
            Text(text = text, style = style, maxLines = 1)
        } else {
            Icon(painter = painterResource(UiR.drawable.ic_schedule), contentDescription = null)
        }
    }
}

/** The part of the button's width the ring leaves for the time. */
private const val RING_ROOM = 0.6f
private val DIGIT = Regex("""\d""")

internal const val SEND_WAIT_BUTTON_TEST_TAG = "composer_send_wait"
