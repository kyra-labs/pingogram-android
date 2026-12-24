package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LongState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import dev.kyralabs.pingogram.core.ui.text.durationText
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * "Not sent · Tap to retry" under the bubble of a message that failed to send (`docs/DESIGN_SYSTEM.md` §2.2), with the
 * error icon, in `onErrorContainer` on an `errorContainer` pill; just "Not sent" where TDLib cannot send it again
 * ([canRetry]). With [canRetry] it is a button that sends the message again ([onRetry]), its touch target 48 dp tall
 * without the label taking more room ([touchTarget]). While Telegram refuses that ([wait]) it says "Not sent · Retry
 * in 45 seconds" and is no button; only its text follows the seconds. A message slow mode refused for not coming
 * alone ([bySlowMode]) says so in place of just "Not sent". Inside a bubble's row, screen readers hear
 * "not sent" in the bubble's description and send it again through its custom action instead.
 */
@Composable
internal fun NotSentLabel(
    canRetry: Boolean,
    wait: ResendWait?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    bySlowMode: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    val interactions = remember { MutableInteractionSource() }
    val seconds = rememberResendSeconds(wait.takeIf { canRetry })
    val retries by remember(canRetry, seconds) { derivedStateOf { canRetry && seconds.longValue == 0L } }
    val target =
        if (retries) {
            Modifier.touchTarget(
                Modifier.clickable(interactions, indication = null, role = Role.Button, onClick = onRetry),
            )
        } else {
            Modifier
        }
    Row(
        modifier =
            modifier
                .then(target)
                .clip(CircleShape)
                .then(if (retries) Modifier.indication(interactions, ripple()) else Modifier)
                .background(scheme.errorContainer)
                .padding(horizontal = spacing.small, vertical = spacing.extraSmall),
        horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(UiR.drawable.ic_error),
            contentDescription = null,
            modifier = Modifier.size(MaterialTheme.sizes.inlineIconSmall),
            tint = scheme.onErrorContainer,
        )
        NotSentText(canRetry, seconds, bySlowMode)
    }
}

/** The label's words; the only part that follows the [seconds] of a wait. */
@Composable
private fun NotSentText(
    canRetry: Boolean,
    seconds: LongState,
    bySlowMode: Boolean,
) {
    val left = seconds.longValue
    Text(
        text =
            when {
                !canRetry && bySlowMode -> stringResource(R.string.chat_not_sent_slow_mode)
                !canRetry -> stringResource(R.string.chat_not_sent)
                left > 0 -> stringResource(R.string.chat_not_sent_wait, durationText(left))
                else -> stringResource(R.string.chat_not_sent_retry)
            },
        color = MaterialTheme.colorScheme.onErrorContainer,
        style = MaterialTheme.typography.labelMedium,
    )
}
