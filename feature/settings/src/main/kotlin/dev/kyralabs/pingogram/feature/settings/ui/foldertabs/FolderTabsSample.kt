package dev.kyralabs.pingogram.feature.settings.ui.foldertabs

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import dev.kyralabs.pingogram.core.domain.repository.FolderTabStyle
import dev.kyralabs.pingogram.core.ui.component.folderIconDrawable
import dev.kyralabs.pingogram.core.ui.sticker.LocalAnimatedStickers
import dev.kyralabs.pingogram.core.ui.sticker.playEffects
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.transition.isReducedMotion
import dev.kyralabs.pingogram.feature.settings.R
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import java.text.NumberFormat
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * A small drawn chat list that follows the folder tabs' settings (owner decision 2026-12-28; `docs/DESIGN_SYSTEM.md`
 * §13.10): the tab bar with "All chats" and the user's first folders, two chats and the navigation bar. A change moves
 * and fades once from the old state to the new one, on the motion scheme's spatial and effects springs, at once with
 * reduced motion and while power saving holds stickers still; everything is read in the draw phase, so nothing
 * recomposes while it moves and it rests after.
 * Decorative: screen readers skip it, and its texts keep their size at every font scale.
 */
@Composable
internal fun FolderTabsSample(
    state: FolderTabsSampleState,
    modifier: Modifier = Modifier,
) {
    val look = sampleLook(state.folders)
    // As every demo: nothing moves with animations off or while power saving holds stickers still.
    val moves = LocalAnimatedStickers.current?.playEffects() ?: !isReducedMotion()
    val motion =
        SampleMotion(
            names = part(state.showsNames, moves),
            icons = part(state.showsIcons, moves),
            counters = part(state.counters, moves),
            edit = part(state.editButton, moves),
            bottom = part(state.atBottom, moves),
        )
    val sizes = MaterialTheme.sizes
    Spacer(
        modifier
            .fillMaxWidth()
            .height(MaterialTheme.spacing.small * SAMPLE_GAPS + (sizes.avatarExtraSmall + sizes.avatarSmall) * 2)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surface)
            .drawBehind { drawSample(look, motion) }
            .clearAndSetSemantics {},
    )
}

/** How far a part of the drawing is shown: its room on the spatial spring, its opacity on the effects spring. */
internal class SamplePart(
    private val roomState: State<Float>,
    private val alphaState: State<Float>,
) {
    /** 0 without the part to 1 with it; the spring may pass 1, never 0. */
    val room: Float get() = roomState.value.coerceAtLeast(0f)
    val alpha: Float get() = alphaState.value.coerceIn(0f, 1f)
}

/** The drawing's parts that come and go with the settings. */
internal class SampleMotion(
    val names: SamplePart,
    val icons: SamplePart,
    val counters: SamplePart,
    val edit: SamplePart,
    val bottom: SamplePart,
)

@Composable
private fun part(
    shown: Boolean,
    moves: Boolean,
): SamplePart {
    val motion = MaterialTheme.motionScheme
    val target = if (shown) 1f else 0f
    val room = if (moves) motion.defaultSpatialSpec<Float>() else snap()
    val alpha = if (moves) motion.defaultEffectsSpec<Float>() else snap()
    return SamplePart(
        animateFloatAsState(target, room, label = "sampleRoom"),
        animateFloatAsState(target, alpha, label = "sampleAlpha"),
    )
}

/** The drawing's tabs, texts, symbols, colors and sizes, measured once per folder list and theme. */
@Composable
private fun sampleLook(folders: ImmutableList<SampleFolder>): SampleLook {
    val measurer = rememberTextMeasurer()
    // The drawing is a picture of the app at its own size: its texts do not grow with the font scale.
    val density = Density(LocalDensity.current.density)
    val nameStyle = MaterialTheme.typography.labelMedium
    val countStyle = MaterialTheme.typography.labelSmall
    val allChats = stringResource(R.string.settings_chat_folder_icon_all)
    val drawn = folders.ifEmpty { PlaceholderFolders }
    val icons = (listOf(ALL_CHATS_ICON) + drawn.map { it.iconName }).map { painterResource(folderIconDrawable(it)) }
    val tabs =
        remember(folders, icons, allChats, nameStyle, countStyle, density.density) {
            val numbers = NumberFormat.getIntegerInstance()
            (listOf(allChats) + drawn.map { it.title }).mapIndexed { index, name ->
                SampleTab(
                    icon = icons[index],
                    name = name.takeIf { it.isNotEmpty() }?.let { measurer.measure(it, nameStyle, density = density) },
                    count = measurer.measure(numbers.format(SampleCounts[index]), countStyle, density = density),
                )
            }
        }
    return SampleLook(
        tabs = tabs,
        edit = painterResource(UiR.drawable.ic_tune),
        navigation =
            listOf(UiR.drawable.ic_chat_filled, UiR.drawable.ic_contacts, UiR.drawable.ic_settings)
                .map { painterResource(it) },
        unread =
            remember(countStyle, density.density) {
                measurer.measure(NumberFormat.getIntegerInstance().format(CHAT_UNREAD), countStyle, density = density)
            },
        theme = SampleTheme(MaterialTheme.colorScheme, MaterialTheme.spacing, MaterialTheme.sizes),
    )
}

/** Stand-ins for an account without folders: no name, so a bar is drawn, and the plain folder symbol. */
private val PlaceholderFolders = persistentListOf(SampleFolder("", null), SampleFolder("", null))

/** The sample counts of "All chats" and the folders after it; the drawing knows no real ones. */
private val SampleCounts = listOf(4, 2, 1, 3)

/** The first drawn chat's unread count. */
private const val CHAT_UNREAD = 3

/** TDLib's icon name of the main list. */
private const val ALL_CHATS_ICON = "All"

/** The gaps above, between and below the tab bar, the chats and the navigation bar. */
private const val SAMPLE_GAPS = 4
