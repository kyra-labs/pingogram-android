package dev.kyralabs.pingogram.feature.chats.ui.snow

import android.app.ActivityManager
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import dev.kyralabs.pingogram.core.ui.theme.PingogramSizes
import dev.kyralabs.pingogram.core.ui.theme.SNOWFALL_MILLIS
import dev.kyralabs.pingogram.core.ui.theme.SnowfallSpec
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused
import dev.kyralabs.pingogram.core.ui.transition.isReducedMotion
import dev.kyralabs.pingogram.feature.chats.navigation.ChatListHeaderActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

/**
 * The Chats tab's holiday snow (`REQUIREMENTS.md` FR-X31, owner decisions 2026-12-24 and 2026-12-25): what its rules
 * say ([HolidaySnowRules]) and the [fall] in its header while it lasts. The Chats tab's route makes it; the archive
 * and the previews have none ([LocalHolidaySnow]). The pieces are built on [background].
 */
@Stable
internal class HolidaySnow(
    private val background: CoroutineContext = Dispatchers.Default,
) {
    private var rules by mutableStateOf<State<HolidaySnowUiState>?>(null)
    private var onStarted: () -> Unit = {}

    /** The snow falling now; null, with nothing composed for it, before it starts and once it has ended. */
    var fall by mutableStateOf<Snowfall?>(null)

    private val mayStart: Boolean get() = rules?.value?.let { it.isAllowed && !it.untilNextOpening } == true

    /** It falls, or would start as soon as the header lets it: false outside the season and once it has fallen. */
    val isDue by derivedStateOf { fall != null || mayStart }

    fun follow(
        rules: State<HolidaySnowUiState>?,
        onStarted: () -> Unit = {},
    ) {
        this.onStarted = onStarted
        this.rules = rules
    }

    /**
     * Lets the snow fall each time its rules and the header allow it ([isCalm]), until either no longer does: then it
     * fades out on [fade], and is gone at once when nobody sees it ([isInSight]). It stays for the next time rather
     * than end with the first: nothing composes while the app is away, so nothing would start it again on the way
     * back from a fall that leaving the app ended.
     */
    suspend fun play(
        fade: AnimationSpec<Float>,
        isCalm: () -> Boolean,
        isInSight: () -> Boolean,
    ) {
        val pieces = withContext(background) { snowPieces() }
        while (true) {
            do {
                snapshotFlow { mayStart && isCalm() }.first { it }
                // The list's rows are in this frame at the latest, so the snow starts after them.
                withFrameNanos {}
            } while (!mayStart || !isCalm())
            fallOnce(pieces, fade, isCalm, isInSight)
        }
    }

    /** Lets [pieces] fall, to their end or as long as [play] says. */
    private suspend fun fallOnce(
        pieces: List<SnowPiece>,
        fade: AnimationSpec<Float>,
        isCalm: () -> Boolean,
        isInSight: () -> Boolean,
    ) {
        val falling = Snowfall(pieces)
        fall = falling
        onStarted()
        try {
            // Whichever comes first ends it.
            merge(
                flow {
                    val end = SNOWFALL_MILLIS.toFloat()
                    animate(0f, end, animationSpec = SnowfallSpec) { time, _ -> falling.time = time }
                    emit(Unit)
                },
                flow {
                    snapshotFlow { rules?.value?.isAllowed == true && isCalm() }.first { !it }
                    animate(1f, 0f, animationSpec = fade) { left, _ -> falling.visibility = left }
                    emit(Unit)
                },
                flow {
                    snapshotFlow(isInSight).first { !it }
                    emit(Unit)
                },
            ).first()
        } finally {
            fall = null
        }
    }
}

/** The Chats tab's [HolidaySnow], or null where the header never has one (the archive, previews). */
internal val LocalHolidaySnow = staticCompositionLocalOf<HolidaySnow?> { null }

/**
 * Whether the holidays' snow is held back: true where a benchmark starts the app and asks for it, as the snow's frames
 * would count among those it measures. `:app`'s activity provides it; no setting, and never true in a release.
 */
val LocalHolidaySnowHeldBack = staticCompositionLocalOf { false }

/**
 * The Chats tab's [HolidaySnow], which follows its rules once the tab's list shows chats ([isListShown]), unless a
 * benchmark holds it back ([LocalHolidaySnowHeldBack]).
 */
@Composable
internal fun rememberHolidaySnow(
    isListShown: Boolean,
    viewModel: @Composable () -> HolidaySnowViewModel = { hiltViewModel() },
): HolidaySnow {
    val snow = remember { HolidaySnow() }
    if (isListShown && !LocalHolidaySnowHeldBack.current) HolidaySnowRules(snow, viewModel)
    return snow
}

/**
 * Has [snow] follow its rules ([viewModel], made only then) from the frame after this one on. The Chats tab composes
 * it with its list's first chats, so the snow adds nothing to the app's start.
 */
@Composable
internal fun HolidaySnowRules(
    snow: HolidaySnow,
    viewModel: @Composable () -> HolidaySnowViewModel,
) {
    var isListDrawn by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        isListDrawn = true
    }
    if (isListDrawn) FollowRules(snow, viewModel())
}

@Composable
private fun FollowRules(
    snow: HolidaySnow,
    viewModel: HolidaySnowViewModel,
) {
    val rules = viewModel.uiState.collectAsStateWithLifecycle()
    DisposableEffect(snow, viewModel, rules) {
        snow.follow(rules) { viewModel.onEvent(HolidaySnowEvent.Started) }
        onDispose { snow.follow(null) }
    }
}

/**
 * The holidays' snow behind the Chats header's content ([LocalHolidaySnow]), as large as [modifier] makes it: it starts
 * once its rules allow it while the header is expanded ([scroll]), nothing is selected ([isSelecting]), no search
 * covers it ([actions]) and the tab is the one in front, and ends early when any of that changes. Never with
 * reduced motion or on a phone the system counts as low on memory. It is decoration: screen readers and touches pass
 * it by. Composes nothing while no snow is due.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HolidaySnowfall(
    scroll: TopAppBarState,
    isSelecting: Boolean,
    actions: ChatListHeaderActions?,
    modifier: Modifier = Modifier,
) {
    val snow = LocalHolidaySnow.current ?: return
    if (!snow.isDue || isReducedMotion() || isLowRamPhone()) return
    val selecting by rememberUpdatedState(isSelecting)
    val header by rememberUpdatedState(actions)
    val paused by rememberUpdatedState(LocalAnimationsPaused.current)
    val lifecycle =
        LocalLifecycleOwner.current.lifecycle
            .currentStateAsState()
    val fade = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    LaunchedEffect(snow) {
        snow.play(
            fade = fade,
            isCalm = {
                scroll.collapsedFraction == 0f && !selecting && header?.isSearchOpen != true && !paused() &&
                    lifecycle.value.isAtLeast(Lifecycle.State.RESUMED)
            },
            isInSight = { lifecycle.value.isAtLeast(Lifecycle.State.STARTED) },
        )
    }
    snow.fall?.let { SnowLayer(it, scroll, modifier) }
}

/** Whether the system counts this phone as low on memory. */
@Composable
private fun isLowRamPhone(): Boolean {
    val context = LocalContext.current
    return remember(context) { context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true }
}

/** Keeps the snow from falling behind this [text] of the header; no modifier at all while no snow falls. */
@Composable
internal fun Modifier.keepsSnowOff(text: SnowText): Modifier {
    val ground = LocalHolidaySnow.current?.fall?.ground ?: return this
    return onGloballyPositioned { ground.place(text, it) }
}

/**
 * Draws [fall], clipped to its own bounds. The clip is its one layer: the header's content above it is not drawn again
 * as it falls. A scroll moves the header's content up ([scroll]); the snow goes with it as it fades.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SnowLayer(
    fall: Snowfall,
    scroll: TopAppBarState,
    modifier: Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val sizes = MaterialTheme.sizes
    Spacer(
        modifier
            .onGloballyPositioned { fall.ground.layer = it }
            .clipToBounds()
            .drawBehind {
                val scrolled = scroll.heightOffset
                if (scrolled == 0f) fall.ground.measure()
                for (index in fall.pieces.indices) {
                    val piece = fall.pieces[index]
                    drawPiece(fall, piece, if (piece.isTertiary) tertiary else primary, scrolled, sizes)
                }
            },
    )
}

/** Draws [piece] of [fall] in [color] where it is now, unless it is still above, landed or faded out. */
private fun DrawScope.drawPiece(
    fall: Snowfall,
    piece: SnowPiece,
    color: Color,
    scrolled: Float,
    sizes: PingogramSizes,
) {
    val fallen = piece.motion.fallen(fall.time)
    if (fallen <= 0f || fallen >= 1f) return
    val across = lerp(sizes.snowPieceMin.toPx(), sizes.snowPieceMax.toPx(), piece.scale)
    val sway = sizes.snowSway.toPx()
    val reach = across / 2 + sway
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val place = lerp(reach, size.width - reach, if (isRtl) 1 - piece.place else piece.place)
    val y = lerp(-across / 2, size.height - scrolled + across / 2, fallen)
    val ground = fall.ground.topBetween(place - reach, place + reach)
    val above = ((ground - y - across / 2) / sizes.snowFade.toPx()).coerceIn(0f, 1f)
    val alpha = piece.alpha * above * fall.visibility
    if (alpha <= 0f) return
    val side = if (isRtl) -1 else 1
    withTransform({
        translate(place + side * sway * piece.motion.swayed(fall.time), y + scrolled)
        rotate(side * piece.motion.turned(fallen), Offset.Zero)
        scale(across, across, Offset.Zero)
    }) { drawPath(piece.shape, color.copy(alpha = alpha)) }
}
