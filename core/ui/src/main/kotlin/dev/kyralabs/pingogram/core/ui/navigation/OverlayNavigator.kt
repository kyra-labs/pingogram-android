package dev.kyralabs.pingogram.core.ui.navigation

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.navigation.FloatingWindow
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestinationBuilder
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavOptions
import androidx.navigation.NavType
import androidx.navigation.Navigator
import androidx.navigation.NavigatorState
import androidx.navigation.compose.LocalOwnersProvider
import androidx.navigation.get
import dev.kyralabs.pingogram.core.ui.trace.OverlayTrace
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlight
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaPageShift
import dev.kyralabs.pingogram.core.ui.transition.MEDIA_FLIGHT_ENABLED
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import dev.kyralabs.pingogram.core.ui.transition.MediaPageShift
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.reflect.KClass
import kotlin.reflect.KType

/**
 * Overlay destinations: full-window screens that Navigation shows above the screen below without leaving it, as it
 * does with dialog destinations, but in the app's own window, inside its `SharedTransitionLayout`, so that content
 * can grow out of the screen below and shrink back into it (the media viewer, `docs/DESIGN_SYSTEM.md` §5).
 *
 * The screen below stays composed, laid out and started (an overlay destination is a [FloatingWindow]): coming back
 * to it composes nothing anew, so the transition back runs on frames that do nothing else (`docs/PERFORMANCE.md` §4:
 * coming back from a pushed screen composes it anew). [OverlayHost] draws the overlays above it, each fading in and
 * out on the default effects spring; it is registered with the `NavController` by [rememberOverlayNavigator].
 */
@Navigator.Name(OverlayNavigator.NAME)
class OverlayNavigator : Navigator<OverlayNavigator.Destination>() {
    // The NavController attaches the navigator when its NavHost sets the graph, after OverlayHost first composes.
    private val attached = MutableStateFlow<NavigatorState?>(null)

    /** Navigation's state of the overlays, once the `NavController` attached the navigator. */
    internal val navigatorState: StateFlow<NavigatorState?> = attached

    /** The host's flight, which carries the media of the destinations that say which they open. */
    internal var flight: MediaFlight? = null

    // The entries whose media left its bubble as they were navigated to, and where that media is; state, so an
    // entry composes again as its media lands.
    private val carried = mutableStateMapOf<String, OverlayCarriage>()

    override fun onAttach(state: NavigatorState) {
        super.onAttach(state)
        attached.value = state
    }

    override fun createDestination(): Destination = Destination(this) {}

    override fun navigate(
        entries: List<NavBackStackEntry>,
        navOptions: NavOptions?,
        navigatorExtras: Extras?,
    ) {
        entries.forEach { entry ->
            // In the frame of the tap, before anything of the destination is composed.
            if (departs(entry)) carried[entry.id] = OverlayCarriage.Away
            state.pushWithTransition(entry)
        }
    }

    /** Sends [entry]'s media off on the host's flight, where there is one; its route is read only then. */
    private fun departs(entry: NavBackStackEntry): Boolean {
        val flight = flight ?: return false
        val media = entry.media
        return media != null && flight.depart(media)
    }

    private val NavBackStackEntry.media: MediaFlightKey?
        get() = (destination as? Destination)?.media?.invoke(this)

    /** Where the media of [entry] is on its flight; null for an entry whose media never left a bubble. */
    internal fun carriage(entry: NavBackStackEntry): OverlayCarriage? = carried[entry.id]

    /**
     * [entry] is leaving: its media flies back to its bubble, and the entry stays as it is until it has landed.
     * Without a bubble to land on the flight just ends, and the entry goes out as any overlay.
     */
    internal fun release(entry: NavBackStackEntry) {
        if (carried[entry.id] == OverlayCarriage.Away) {
            val lands = flight?.land { carried[entry.id] = OverlayCarriage.Landed } == true
            if (lands) carried[entry.id] = OverlayCarriage.Landing else carried.remove(entry.id)
        }
    }

    /**
     * [entry] is leaving and no flight takes its media home, as with reduced motion: focus goes back to the profile
     * picture that was tapped, where it shows. A landing asks for it itself.
     */
    internal fun focusProfilePicture(entry: NavBackStackEntry) {
        if (carried[entry.id] != null) return
        val picture = entry.media?.takeIf { it.place.isProfile }?.let { flight?.origins?.get(it) }
        picture?.landingFocus?.request()
    }

    /**
     * [entry] left the composition: nothing is kept of its media's flight. An entry whose media has landed has no
     * flight any more: the one the host shows by then is another entry's.
     */
    internal fun forget(entry: NavBackStackEntry) {
        val was = carried.remove(entry.id)
        if (was != null && was != OverlayCarriage.Landed) flight?.drop()
    }

    override fun popBackStack(
        popUpTo: NavBackStackEntry,
        savedState: Boolean,
    ) {
        state.popWithTransition(popUpTo, savedState)
    }

    /** [entry] finished coming in (it is resumed) or going out (it is destroyed). */
    internal fun onTransitionComplete(entry: NavBackStackEntry) = state.markTransitionComplete(entry)

    /**
     * An overlay destination: its [content], in the [AnimatedVisibilityScope] it fades in and out with. With [media],
     * the chat and message whose media an entry opens, that media flies out of its bubble as the entry is navigated to.
     */
    class Destination(
        navigator: OverlayNavigator,
        internal val media: ((NavBackStackEntry) -> MediaFlightKey?)? = null,
        internal val content: @Composable AnimatedVisibilityScope.(NavBackStackEntry) -> Unit,
    ) : NavDestination(navigator),
        FloatingWindow

    companion object {
        /** The navigator's name, on the back stack Navigation saves. */
        const val NAME = "overlay"
    }
}

/** Builds an [OverlayNavigator.Destination] for the type-safe route [route]. */
class OverlayNavigatorDestinationBuilder(
    private val overlayNavigator: OverlayNavigator,
    route: KClass<*>,
    typeMap: Map<KType, @JvmSuppressWildcards NavType<*>>,
    private val media: ((NavBackStackEntry) -> MediaFlightKey?)? = null,
    private val content: @Composable AnimatedVisibilityScope.(NavBackStackEntry) -> Unit,
) : NavDestinationBuilder<OverlayNavigator.Destination>(overlayNavigator, route, typeMap) {
    override fun instantiateDestination(): OverlayNavigator.Destination =
        OverlayNavigator.Destination(overlayNavigator, media, content)
}

/**
 * Adds an overlay destination of route [T] ([OverlayNavigator]): [content] above the screen below, which stays.
 * With [media], the chat and message whose media an entry opens, that media flies out of its bubble into the
 * destination (`docs/adr/0053-media-viewer-flight.md`). The `NavController` must have the navigator
 * ([rememberOverlayNavigator]).
 */
inline fun <reified T : Any> NavGraphBuilder.overlay(
    typeMap: Map<KType, @JvmSuppressWildcards NavType<*>> = emptyMap(),
    noinline media: ((NavBackStackEntry) -> MediaFlightKey?)? = null,
    noinline content: @Composable AnimatedVisibilityScope.(NavBackStackEntry) -> Unit,
) {
    val navigator = provider[OverlayNavigator::class]
    destination(OverlayNavigatorDestinationBuilder(navigator, T::class, typeMap, media, content))
}

/**
 * The [OverlayNavigator] of [navController], added to it the first time: before its `NavHost` sets the graph, which
 * needs the navigator for its overlay destinations, also when it restores a saved back stack.
 */
@Composable
fun rememberOverlayNavigator(navController: NavHostController): OverlayNavigator =
    remember(navController) {
        val provider = navController.navigatorProvider
        // getNavigator throws while the provider has none of that name.
        runCatching { provider.getNavigator<OverlayNavigator>(OverlayNavigator.NAME) }.getOrNull()
            ?: OverlayNavigator().also { provider.addNavigator(it) }
    }

/**
 * [below], the app's screens and its `NavHost`, with the overlay destinations of [navigator] above them
 * ([OverlayNavigator]). Each overlay fades in and out on the default effects spring, in an [AnimatedVisibilityScope]
 * its content shares elements with (`ProvideNavAnimatedVisibilityScope`), and keeps its saved state while it is on the
 * back stack. While one shows, what is below takes no touches, no keyboard focus and is hidden from screen readers, as
 * below a dialog; it stays composed and drawn, unless the top overlay settled and covers it completely
 * ([CoverBelow]): then it stays composed and measured but is not placed, so it draws nothing and no animation of it
 * plays under the overlay (`docs/PERFORMANCE.md`, "Overdraw"). Its endless animations stand still
 * ([LocalAnimationsPaused]) from an overlay's first frame to the last of its way out, so what moves below does not
 * record its layer again in every frame of the transform. While one shows, and until the system bars are shown again
 * after it, the bars' insets stay as if they were shown ([HoldBarInsets]): an overlay that hides them moves nothing
 * below it.
 *
 * With a [flight] (`docs/adr/0053-media-viewer-flight.md`), the host draws its scrim and its still between the screens
 * and the overlays ([MediaFlightHost]) and hands the flight to both ([LocalMediaFlight]). An overlay whose media left
 * its bubble as it was navigated to shows from its first frame, with no fade of its own and nothing holding it back:
 * the flight's scrim is its background. As it leaves, its media flies back to its bubble: the overlay takes no
 * touches from that frame, stays as it is until the media has landed, and is gone in the frame it does. By default
 * the flight is one given from above the host, else the host's own where the build has flights on.
 *
 * While an overlay is drawn, until its way out ended, the host carries [OVERLAY_TEST_TAG]: an overlay's own content
 * leaves the semantics in the first frame of its way out, so the benchmarks wait for this tag to know it is gone.
 */
@Composable
fun OverlayHost(
    navigator: OverlayNavigator,
    modifier: Modifier = Modifier,
    flight: MediaFlight? = LocalMediaFlight.current ?: if (MEDIA_FLIGHT_ENABLED) remember { MediaFlight() } else null,
    below: @Composable () -> Unit,
) {
    val navigatorState by navigator.navigatorState.collectAsState()
    val backStack =
        navigatorState
            ?.backStack
            ?.collectAsState()
            ?.value
            .orEmpty()
    val transitions =
        navigatorState
            ?.transitionsInProgress
            ?.collectAsState()
            ?.value
            .orEmpty()
    val saveableStateHolder = rememberSaveableStateHolder()
    // The overlays still to draw: those on the back stack, and above them those going out.
    val shown = remember(backStack, transitions) { backStack + transitions.filter { it !in backStack } }
    // What each overlay says of the screen below; the top one's decides whether it is placed.
    val covers = remember { OverlayCovers() }
    val topCover = backStack.lastOrNull()?.let(covers::of)
    val paused = rememberBelowPaused(overlays = shown.size, flight)
    // The one overlay the flight carried in keeps the screen below placed under it.
    val flown = backStack.singleOrNull()?.takeIf { flight != null }
    HoldBarInsets(overlaid = shown.isNotEmpty())
    Box(if (shown.isEmpty()) modifier else modifier.testTag(OVERLAY_TEST_TAG)) {
        Box(
            Modifier
                .fillMaxSize()
                .then(if (backStack.isEmpty()) Modifier else Covered)
                .belowCovered(topCover, flown, navigator),
        ) {
            CompositionLocalProvider(
                LocalAnimationsPaused provides paused,
                LocalMediaFlight provides flight,
                content = below,
            )
        }
        if (flight != null) OverlayFlight(navigator, flight, belowPlaced = { navigator.belowPlaced(topCover, flown) })
        shown.forEach { entry ->
            key(entry.id) {
                CompositionLocalProvider(
                    LocalOverlayCover provides covers.of(entry),
                    LocalMediaFlight provides flight,
                ) {
                    val visible = entry in backStack
                    OverlayEntry(
                        navigator = navigator,
                        entry = entry,
                        visible = visible,
                        restored = entry !in transitions || navigator.carriage(entry) != null,
                        saveableStateHolder = saveableStateHolder,
                    )
                    if (!visible) {
                        SideEffect { navigator.release(entry) }
                        LaunchedEffect(navigator) { navigator.focusProfilePicture(entry) }
                    }
                }
            }
        }
    }
    SideEffect { covers.keepOnly(shown) }
}

/**
 * One overlay, [visible] while on the back stack, fading in (at once when [restored] with the back stack) and out on
 * the default effects spring; Navigation hears when it came in or went out. Leaving while it hides the screen below,
 * it goes out a frame later, after that screen is placed again ([rememberExitReleased]).
 *
 * Its content is composed hidden first (the transition at [EnterExitState.PreEnter]), and comes in once it is ready: as
 * soon as nothing in it holds the way in back ([PostponeOverlayEnter]), a frame after it first composed, or after
 * [OVERLAY_ENTER_TIMEOUT_MILLIS] at most. Content shared with the screen below (a container transform) has its own
 * bounds then, instead of growing into a page that has nothing on it yet.
 */
@Composable
private fun OverlayEntry(
    navigator: OverlayNavigator,
    entry: NavBackStackEntry,
    visible: Boolean,
    restored: Boolean,
    saveableStateHolder: SaveableStateHolder,
) {
    val destination = entry.destination as OverlayNavigator.Destination
    val gate = remember { OverlayEnterGate() }
    val pageShift = remember { MediaPageShift() }
    val started = rememberEnterStarted(gate, restored)
    val carriage = navigator.carriage(entry)
    val sliced = remember { carriage != null }
    // A carried overlay never fades out: it stays as it is while its media flies back, from the composition that
    // pops it (its media is still away then, sent back right after), and is gone when the media has landed.
    val exitReleased = rememberExitReleased(visible) && carriage == null
    val state = remember { MutableTransitionState(if (restored) EnterExitState.Visible else EnterExitState.PreEnter) }
    state.targetState = overlayTarget(visible, exitReleased, started)
    val transition = rememberTransition(state, label = "overlay")
    val motionScheme = MaterialTheme.motionScheme
    // In on the default effects spring, out on the fast one, as every fade (docs/DESIGN_SYSTEM.md §5.1, Q-02).
    val alpha =
        transition.animateFloat(
            {
                if (targetState == EnterExitState.Visible) {
                    motionScheme.defaultEffectsSpec()
                } else {
                    motionScheme.fastEffectsSpec()
                }
            },
            label = "overlayAlpha",
        ) { if (it == EnterExitState.Visible) 1f else 0f }
    val scope = remember(transition) { OverlayVisibility(transition) }
    val faded = !visible && state.isIdle && state.currentState == EnterExitState.PostExit
    val gone = faded || carriage == OverlayCarriage.Landed
    // A carried overlay's sections are its flight's, which traces them.
    if (carriage == null) OverlayTransitionTrace(state)
    if (!gone) {
        // The overlay's fade multiplies each of its draws' alpha (ModulateAlpha) instead of rendering the whole window
        // into an offscreen buffer first in every frame of the fade, as a plain alpha layer does: its content is a
        // scrim and what is over it, and the media a container transform shares is drawn in the transform's own overlay
        // with its own fade (docs/audit/performance-review-2026-11.md, M1).
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    this.alpha = navigator.drawnAlpha(entry, alpha.value)
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }.overlayTouches(visible, pageShift.takeIf { carriage != null }),
        ) {
            CompositionLocalProvider(
                LocalOverlayEnterGate provides gate,
                LocalMediaPageShift provides pageShift,
            ) {
                // Carried in by its media's flight, its content is composed beside the flight's frames.
                if (sliced) {
                    CarriedContent(navigator, entry, visible) {
                        entry.LocalOwnersProvider(
                            saveableStateHolder,
                        ) { destination.content(scope, entry) }
                    }
                } else {
                    entry.LocalOwnersProvider(saveableStateHolder) { destination.content(scope, entry) }
                }
            }
        }
    }
    // Not while its way out is held at Visible: it has not gone yet.
    val settled = if (visible) state.isIdle && state.currentState == EnterExitState.Visible else gone
    ShownInFullEffect(visible, state)
    if (settled) {
        LaunchedEffect(visible) { completeTransition(navigator, entry, visible, saveableStateHolder) }
    }
    ForgetWhenLeft(navigator, entry)
}

/**
 * Where an overlay's transition goes: out once it left the back stack (not [visible]) and its way out may start
 * ([exitReleased]), still shown in full meanwhile, while the screen it hid is placed again; in once its way in
 * [started], and hidden until then.
 */
private fun overlayTarget(
    visible: Boolean,
    exitReleased: Boolean,
    started: Boolean,
): EnterExitState =
    when {
        !visible && exitReleased -> EnterExitState.PostExit
        !visible || started -> EnterExitState.Visible
        else -> EnterExitState.PreEnter
    }

/**
 * Tells Navigation that [entry]'s transition ended. Once it is gone (not [visible]), its content left the composition
 * in this frame, and Navigation destroys the entry (clearing its view models) in the next one, so the frame that
 * uncovers the screen below does not do both (docs/audit/performance-review-2026-11.md, M2); its saved state goes too.
 */
private suspend fun completeTransition(
    navigator: OverlayNavigator,
    entry: NavBackStackEntry,
    visible: Boolean,
    saveableStateHolder: SaveableStateHolder,
) {
    if (visible) {
        navigator.onTransitionComplete(entry)
    } else {
        withFrameNanos {}
        navigator.onTransitionComplete(entry)
        saveableStateHolder.removeState(entry.id)
    }
}

/**
 * [OverlayTrace]'s sections of [state]'s transitions: `overlayEnter` from the frame the overlay starts coming in until
 * it settled, `overlayExit` from the frame it starts going out until it is gone (`docs/PERFORMANCE.md` §9). Nothing
 * for an overlay restored visible.
 */
@Composable
private fun OverlayTransitionTrace(state: MutableTransitionState<EnterExitState>) {
    val target = state.targetState
    val settled = state.isIdle
    LaunchedEffect(target, settled) {
        when {
            target == EnterExitState.Visible && !settled -> OverlayTrace.begin(OverlayTrace.ENTER)
            target == EnterExitState.Visible -> OverlayTrace.end(OverlayTrace.ENTER)
            target == EnterExitState.PostExit && !settled -> OverlayTrace.begin(OverlayTrace.EXIT)
            target == EnterExitState.PostExit -> OverlayTrace.end(OverlayTrace.EXIT)
        }
    }
}

/**
 * Whether the overlay may come in: at once when [restored], else once nothing holds [gate], a frame after its content
 * first composed, or after [OVERLAY_ENTER_TIMEOUT_MILLIS] at most.
 */
@Composable
private fun rememberEnterStarted(
    gate: OverlayEnterGate,
    restored: Boolean,
): Boolean {
    var started by remember { mutableStateOf(restored) }
    if (!started) {
        LaunchedEffect(gate) {
            withTimeoutOrNull(OVERLAY_ENTER_TIMEOUT_MILLIS) {
                // The content's holds come with its first composition, applied before the next frame.
                withFrameNanos {}
                snapshotFlow { gate.isHeld }.first { !it }
            }
            started = true
        }
    }
    return started
}

/** An overlay's [AnimatedVisibilityScope]: its own [transition], which its content stays composed through. */
private class OverlayVisibility(
    override val transition: Transition<EnterExitState>,
) : AnimatedVisibilityScope

/**
 * Holds the way in of the overlay destination this is composed in ([OverlayHost]) while [ready] is false: its content
 * stays hidden, composed, until it has what it shows (at most [OVERLAY_ENTER_TIMEOUT_MILLIS] after it first composed).
 * Nothing outside an overlay destination.
 */
@Composable
fun PostponeOverlayEnter(ready: Boolean) {
    val gate = LocalOverlayEnterGate.current ?: return
    if (!ready) {
        DisposableEffect(gate) {
            gate.hold()
            onDispose { gate.release() }
        }
    }
}

/** How many parts of an overlay's content hold its way in ([PostponeOverlayEnter]); main thread only. */
private class OverlayEnterGate {
    private var holds by mutableIntStateOf(0)

    val isHeld: Boolean get() = holds > 0

    fun hold() {
        holds++
    }

    fun release() {
        holds--
    }
}

private val LocalOverlayEnterGate = staticCompositionLocalOf<OverlayEnterGate?> { null }

/** [OverlayHost]'s tag while an overlay is drawn, until its way out ended. */
const val OVERLAY_TEST_TAG = "overlay"

/** The longest an overlay's content may hold its way in ([PostponeOverlayEnter]): it then comes in as it is. */
const val OVERLAY_ENTER_TIMEOUT_MILLIS = 500L

/** Content below an overlay: no touches reach it through the overlay, and no focus or screen reader enters it. */
internal val Covered =
    Modifier
        .clearAndSetSemantics {}
        .focusProperties { canFocus = false }
        .focusGroup()
        .focusProperties { onEnter = { cancelFocusChange() } }

/**
 * What an overlay does with touches: takes them all while [visible], none while it goes out, placed aside by
 * [flownShift] where its media flies back.
 */
private fun Modifier.overlayTouches(
    visible: Boolean,
    flownShift: MediaPageShift?,
): Modifier =
    when {
        visible -> then(TouchBlocker)
        flownShift != null -> landingOut(flownShift)
        else -> then(GoingOut)
    }

/**
 * An overlay going out: still drawn as it fades and its shared content shrinks back into the screen below, but out of
 * the way at once, so the screen below takes touches, focus and screen readers from the first frame of the way out
 * rather than once the transition settled, which with a photo's container transform was most of a second. Its node
 * reports no size, so no touch finds it; its content keeps its own size and place, so nothing of it moves.
 */
private val GoingOut =
    Modifier
        .clearAndSetSemantics {}
        .focusProperties { canFocus = false }
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(0, 0) { placeable.place(0, 0) }
        }

/** Takes every touch an overlay's content leaves, so none reaches the screen below. */
private val TouchBlocker =
    Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent()
        }
    }
