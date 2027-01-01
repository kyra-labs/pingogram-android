package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import dev.kyralabs.pingogram.core.ui.component.DelayedLoadingIndicator
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/**
 * A conversation or a forum's topics on their way: the loading indicator, and after [SlowAfter] also words that say it
 * takes long, with "Try again" ([onRetry]). The indicator goes on meanwhile, as they can still come. A wait starts anew
 * with "Try again", and once the chat is found ([isChatFound]): a topic or thread is asked for before its messages are.
 */
@Composable
internal fun ChatLoading(
    isChatFound: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isSlow by rememberIsSlow(isChatFound)
    ChatLoadingBody(
        isSlow = isSlow,
        onRetry = {
            isSlow = false
            onRetry()
        },
        modifier = modifier,
    )
}

/** The next page on its way, below the ones that are there: as [ChatLoading], in its own height. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MoreLoading(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isSlow by rememberIsSlow()
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        LoadingIndicator()
        SlowNotice(
            isSlow = isSlow,
            onRetry = {
                isSlow = false
                onRetry()
            },
        )
    }
}

/** Whether a wait takes longer than [SlowAfter]; set to false, or with other [inputs], it starts anew. */
@Composable
private fun rememberIsSlow(vararg inputs: Any?): MutableState<Boolean> {
    val isSlow = rememberSaveable(*inputs) { mutableStateOf(false) }
    LaunchedEffect(isSlow, isSlow.value) {
        if (!isSlow.value) {
            delay(SlowAfter)
            isSlow.value = true
        }
    }
    return isSlow
}

/** The loading indicator in the middle, with the words and "Try again" ([onRetry]) below it if [isSlow]. */
@Composable
internal fun ChatLoadingBody(
    isSlow: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        // Centered while it fits, else it scrolls, e.g. in landscape at 200% font scale with the keyboard open.
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DelayedLoadingIndicator()
        SlowNotice(isSlow, onRetry)
    }
}

/** The words and "Try again" ([onRetry]) grow in below the indicator once the wait [isSlow]. */
@Composable
private fun ColumnScope.SlowNotice(
    isSlow: Boolean,
    onRetry: () -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = isSlow,
        enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
        exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
    ) {
        SlowWords(onRetry)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SlowWords(onRetry: () -> Unit) {
    val spacing = MaterialTheme.spacing
    Column(
        modifier = Modifier.padding(horizontal = spacing.windowMarginCompact, vertical = spacing.medium),
        verticalArrangement = Arrangement.spacedBy(spacing.medium),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.chat_loading_slow),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge,
        )
        FilledTonalButton(onClick = onRetry, shapes = ButtonDefaults.shapes()) {
            Text(stringResource(R.string.chat_retry), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * How long a conversation or a forum's topics load before they say that this takes long. A load asked for again by
 * then sends a new request rather than wait for the one that hangs (`HistoryLoads` and `TopicPageLoads`, after 8
 * seconds).
 */
internal val SlowAfter = 10.seconds

@PingogramPreviews
@Composable
private fun ChatLoadingSlowPreview() {
    PingogramPreview { ChatLoadingBody(isSlow = true, onRetry = {}) }
}
