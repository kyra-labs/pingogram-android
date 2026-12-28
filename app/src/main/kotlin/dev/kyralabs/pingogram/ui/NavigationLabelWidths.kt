package dev.kyralabs.pingogram.ui

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.view.View
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.EmojiSupportMatch
import androidx.compose.ui.text.PlatformParagraphStyle
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import dev.kyralabs.pingogram.core.ui.theme.pingogramTypography
import dev.kyralabs.pingogram.core.ui.theme.trackingOf
import dev.kyralabs.pingogram.navigation.TopLevelDestination
import java.util.concurrent.ConcurrentHashMap

/**
 * How wide the floating navigation bar's labels are, kept for the process (`docs/PERFORMANCE.md` §2): every tab's label
 * in `labelLarge`, and as the selected tab's in `labelLargeEmphasized`. [labelsFit] adds the tabs' padding and the
 * selected tab's icon to decide whether the labels show; a tab's ripple reaches as far as they make it wide
 * ([navigationTabRippleRadius]).
 *
 * Measuring the three labels in two styles cost the first frame of every start (`StartupBenchmark`, without a baseline
 * profile: cold +19%, the warm first frame +18–22% after #494). Now [warmUp] measures them off the main thread while
 * the activity is created, so the first frame finds the width here; a warm start, in the same process, measures
 * nothing. Where the first frame asks for a [Key] [warmUp] did not measure (high contrast's grade, another language
 * before Android 13), [labelsFit] measures in the same way, so the labels never switch after.
 */
internal object NavigationLabelWidths {
    /** What the labels' width depends on. */
    data class Key(
        val labels: List<String>,
        val label: TextStyle,
        val emphasized: TextStyle,
        val density: Float,
        val fontScale: Float,
        val layoutDirection: LayoutDirection,
    )

    /** Each label's width in pixels, in the tabs' order: at rest ([resting]) and as the selected tab's ([selected]). */
    data class Widths(
        val resting: List<Int>,
        val selected: List<Int>,
    ) {
        /** All labels together where the one that grows most is selected. */
        val total: Int = resting.sum() + resting.indices.maxOf { selected[it] - resting[it] }
    }

    private val widths = ConcurrentHashMap<Key, Widths>()

    /** The labels' widths of [key]: kept, or measured with the [TextMeasurer] [measurer] makes and kept. */
    fun widths(
        key: Key,
        measurer: () -> TextMeasurer,
    ): Widths = widths[key] ?: measure(key, measurer()).also { widths[key] = it }

    /** The widths kept for [key], if any. */
    fun cached(key: Key): Widths? = widths[key]

    /**
     * Measures the labels as the first frame will ask for them, with the context's language, density, font scale and
     * bold text and the standard contrast's typography. Blocking: runs on a background thread.
     */
    fun warmUp(context: Context) {
        val configuration = context.resources.configuration
        val density = Density(context)
        val typography =
            pingogramTypography(
                fontWeightAdjustment = configuration.weightAdjustment(),
                tracking = trackingOf(configuration.locales[0]),
            )
        val key =
            Key(
                labels = TopLevelDestination.entries.map { context.getString(it.label) },
                label = typography.labelLarge,
                emphasized = typography.labelLargeEmphasized,
                density = density.density,
                fontScale = density.fontScale,
                layoutDirection =
                    if (configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
                        LayoutDirection.Rtl
                    } else {
                        LayoutDirection.Ltr
                    },
            )
        widths(key) { TextMeasurer(createFontFamilyResolver(context), density, key.layoutDirection) }
    }

    /** Forgets every width, for tests. */
    fun clear() = widths.clear()

    /**
     * Measures the labels' widths of [key] with [measurer], keeping nothing, without emoji support: Compose's emoji
     * status makes its snapshot state on the first paragraph with emoji support, on that paragraph's thread. Made by
     * [warmUp] after a composition took its snapshot, it could not be read in that composition, and the first frame
     * measuring the labels as well ([rememberNavigationLabelWidths]) threw. The labels hold no emoji, so the widths
     * are the same.
     */
    fun measure(
        key: Key,
        measurer: TextMeasurer,
    ): Widths {
        fun width(
            label: String,
            style: TextStyle,
        ): Int = measurer.measure(label, style, maxLines = 1).size.width

        val labelStyle = key.label.withoutEmojiSupport()
        val emphasizedStyle = key.emphasized.withoutEmojiSupport()
        return Widths(
            resting = key.labels.map { width(it, labelStyle) },
            selected = key.labels.map { width(it, emphasizedStyle) },
        )
    }

    private fun TextStyle.withoutEmojiSupport(): TextStyle {
        val paragraph = platformStyle?.paragraphStyle ?: PlatformParagraphStyle.Default
        return copy(
            platformStyle =
                PlatformTextStyle(
                    spanStyle = platformStyle?.spanStyle,
                    paragraphStyle = PlatformParagraphStyle(EmojiSupportMatch.None, paragraph.includeFontPadding),
                ),
        )
    }

    /** Bold text's weight adjustment (Android 12+), as `PingogramTheme` passes it to the typography. */
    private fun Configuration.weightAdjustment(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            fontWeightAdjustment.takeIf { it != Configuration.FONT_WEIGHT_ADJUSTMENT_UNDEFINED } ?: 0
        } else {
            0
        }
}

/**
 * The bar's labels' widths in this composition: measured off the first frame by [NavigationLabelWidths.warmUp], and
 * here only where it did not.
 */
@Composable
internal fun rememberNavigationLabelWidths(): NavigationLabelWidths.Widths {
    val key = rememberNavigationLabelsKey()
    val textMeasurer = rememberTextMeasurer(cacheSize = 0)
    return remember(key) { NavigationLabelWidths.widths(key) { textMeasurer } }
}

/**
 * What the bar's labels' width depends on in this composition ([NavigationLabelWidths.Key]): the labels, their styles,
 * the density and the layout direction.
 */
@Composable
internal fun rememberNavigationLabelsKey(): NavigationLabelWidths.Key {
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val labels = TopLevelDestination.entries.map { stringResource(it.label) }
    return remember(labels, typography, density, layoutDirection) {
        NavigationLabelWidths.Key(
            labels = labels,
            label = typography.labelLarge,
            emphasized = typography.labelLargeEmphasized,
            density = density.density,
            fontScale = density.fontScale,
            layoutDirection = layoutDirection,
        )
    }
}
