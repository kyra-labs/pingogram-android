package dev.kyralabs.pingogram.feature.chats.ui

import android.content.res.Resources
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.transition.isReducedMotion
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.navigation.HeaderPage
import dev.kyralabs.pingogram.feature.chats.navigation.headerButtonTransform
import dev.kyralabs.pingogram.feature.chats.navigation.opensHeaderPage
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.roundToInt
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The Chats tab's [HeaderDownloads] ([HeaderDownloadsViewModel]), provided by its route and read by its header's
 * Downloads button alone, so the progress changing recomposes nothing else. Hidden in the archive and previews.
 */
internal val LocalHeaderDownloads = staticCompositionLocalOf<() -> HeaderDownloads> { { HeaderDownloads.Hidden } }

/**
 * Downloads (`docs/DESIGN_SYSTEM.md` §6 "Downloads", Entry (1)): a [TopBarAction], after Unanswered and before search,
 * shown while a download the user started runs and for a few seconds after the last one ended
 * ([LocalHeaderDownloads]), coming and going as Drafts' and Unanswered's do. Inside it the download symbol in a
 * determinate wavy ring at the downloads' progress, its value following on the motion scheme's default effects spring
 * in the draw phase; once they are done the symbol turns into the check until the button leaves. With animations off
 * ([isReducedMotion]) the ring jumps to its value, the symbol changes at once and the wave stays still. Its tooltip and
 * screen readers say "Downloads, 3 files, 45%" ("Downloads, done"). A tap opens the page, which grows out of the
 * button ([headerButtonTransform]).
 */
@Composable
internal fun HeaderDownloadsButton(onClick: () -> Unit) {
    val downloads = LocalHeaderDownloads.current
    val shown by remember(downloads) { derivedStateOf { downloads() != HeaderDownloads.Hidden } }
    if (!shown) return
    val resources = LocalResources.current
    // Only a change of the words recomposes the button: the percentage, the files or the end.
    val label by remember(downloads, resources) {
        derivedStateOf { downloadsLabel(downloads(), resources) }
    }
    TopBarAction(
        label = label,
        onClick = opensHeaderPage(HeaderPage.Downloads, onClick),
        modifier = Modifier.headerButtonTransform(HeaderPage.Downloads),
    ) {
        DownloadsRing(downloads)
    }
}

/** The symbol, or the check once done, in a ring at [downloads]' progress. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DownloadsRing(downloads: () -> HeaderDownloads) {
    val reduced = isReducedMotion()
    val done by remember(downloads) { derivedStateOf { downloads() == HeaderDownloads.Done } }
    val progress = remember { Animatable(downloads().ringValue) }
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    LaunchedEffect(downloads, reduced, spec) {
        snapshotFlow { downloads().ringValue }.collectLatest { value ->
            if (reduced) progress.snapTo(value) else progress.animateTo(value, spec)
        }
    }
    Box(Modifier.fillMaxSize().padding(MaterialTheme.spacing.extraSmall), contentAlignment = Alignment.Center) {
        CircularWavyProgressIndicator(
            progress = { progress.value },
            modifier = Modifier.matchParentSize(),
            amplitude = if (reduced || done) Still else WavyProgressIndicatorDefaults.indicatorAmplitude,
        )
        val motion = MaterialTheme.motionScheme
        AnimatedContent(
            targetState = done,
            transitionSpec = {
                if (reduced) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    (scaleIn(motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec())) togetherWith
                        (scaleOut(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()))
                }
            },
            label = "downloadsSymbol",
        ) { isDone ->
            Icon(
                painterResource(if (isDone) UiR.drawable.ic_check else UiR.drawable.ic_download),
                contentDescription = null,
                modifier = Modifier.size(MaterialTheme.sizes.inlineIcon),
            )
        }
    }
}

/** "Downloads, 3 files, 45%", "Downloads, 3 files" while no size is known, or "Downloads, done". */
internal fun downloadsLabel(
    downloads: HeaderDownloads,
    resources: Resources,
): String {
    val title = resources.getString(R.string.downloads_title)
    return when (downloads) {
        is HeaderDownloads.Running -> {
            val files = resources.getQuantityString(R.plurals.downloads_header_files, downloads.files, downloads.files)
            val percent = downloads.progress?.let { (it * PERCENT).roundToInt() }
            if (percent != null) {
                resources.getString(R.string.downloads_header_progress, title, files, percent)
            } else {
                resources.getString(R.string.downloads_header_files_only, title, files)
            }
        }

        HeaderDownloads.Done -> {
            resources.getString(R.string.downloads_header_done, title)
        }

        HeaderDownloads.Hidden -> {
            title
        }
    }
}

/** The ring's value: the progress while running (none while no size is known), full once done. */
private val HeaderDownloads.ringValue: Float
    get() =
        when (this) {
            is HeaderDownloads.Running -> progress ?: 0f
            HeaderDownloads.Done -> 1f
            HeaderDownloads.Hidden -> 0f
        }

/** A wave that does not move. */
private val Still: (Float) -> Float = { 0f }

private const val PERCENT = 100

/** Three files downloading, 45% of the way. */
private val PreviewRunning = HeaderDownloads.Running(files = 3, progress = 0.45f)

@PingogramPreviews
@Composable
private fun HeaderDownloadsButtonPreview() {
    PingogramPreview {
        Row {
            for (state in listOf(PreviewRunning, HeaderDownloads.Done)) {
                CompositionLocalProvider(LocalHeaderDownloads provides { state }) {
                    HeaderDownloadsButton(onClick = {})
                }
            }
        }
    }
}
