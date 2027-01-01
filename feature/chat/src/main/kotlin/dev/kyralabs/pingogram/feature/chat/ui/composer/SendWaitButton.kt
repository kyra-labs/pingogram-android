package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.DpSize
import dev.kyralabs.pingogram.core.ui.component.CountdownIndicator
import dev.kyralabs.pingogram.core.ui.haptics.LocalAppHaptics
import dev.kyralabs.pingogram.core.ui.text.durationText
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.SendWait
import dev.kyralabs.pingogram.feature.chat.ui.rememberResendSeconds
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The composer's round button while a group's slow mode makes the user wait (`docs/DESIGN_SYSTEM.md` §6 Composer):
 * the time left ([sendWaitText]) inside [CountdownIndicator]'s ring, on a quiet container ([sendWaitColors]); a clock
 * where the time does not fit or is not known yet. A tap explains ([onExplain]); where a written text can be
 * scheduled ([onSchedule]), a long press and screen readers' action offer "Schedule". Only [WaitFace] reads the
 * seconds, so nothing else composes again as they count; they are heard in [announcedCountdownSeconds]' steps.
 */
@Composable
internal fun SendWaitButton(
    wait: SendWait,
    onExplain: () -> Unit,
    size: DpSize,
    onSchedule: (() -> Unit)? = null,
) {
    // In the steps screen readers hear, so the button composes again at most every 15 seconds.
    val spoken by rememberResendSeconds(wait.counted, spoken = true)
    val heard =
        if (wait.until == null) {
            stringResource(R.string.composer_slow_mode_sending)
        } else {
            stringResource(R.string.composer_slow_mode_wait, durationText(spoken))
        }
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    val haptics = LocalAppHaptics.current
    val schedule = stringResource(R.string.composer_schedule)
    val actions = listOfNotNull(onSchedule?.let { CustomAccessibilityAction(schedule) { it().let { true } } })
    val openMenu =
        remember(haptics) {
            {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                menuOpen = true
            }
        }
    Box {
        FilledIconButton(
            onClick = onExplain,
            modifier =
                Modifier
                    .size(size)
                    .testTag(SEND_WAIT_BUTTON_TEST_TAG)
                    .longPress(onSchedule != null, openMenu)
                    .semantics {
                        contentDescription = heard
                        liveRegion = LiveRegionMode.Polite
                        customActions = actions
                    },
            shapes = composerActionShapes(),
            colors = sendWaitColors(),
        ) { WaitFace(wait, size) }
        DropdownMenu(expanded = menuOpen && onSchedule != null, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(schedule) },
                onClick = {
                    menuOpen = false
                    onSchedule?.invoke()
                },
                leadingIcon = { Icon(painterResource(UiR.drawable.ic_schedule), null) },
            )
        }
    }
}

/**
 * The waiting button's colors: the filled button's disabled container, which stays quiet beside the field, with the
 * time, the clock and the ring in `onSurfaceVariant`, since the time is information and has to be readable.
 */
@Composable
internal fun sendWaitColors(): IconButtonColors =
    IconButtonDefaults.filledIconButtonColors(
        containerColor = IconButtonDefaults.filledIconButtonColors().disabledContainerColor,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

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
