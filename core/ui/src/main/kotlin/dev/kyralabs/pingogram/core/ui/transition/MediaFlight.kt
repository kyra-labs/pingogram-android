package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where a [MediaFlight] is. */
enum class MediaFlightPhase {
    /** No media is away from its bubble: nothing follows the flight. */
    Idle,

    /** On its way from the bubble to the viewer. */
    Opening,

    /** At the viewer, at rest or held by the finger. */
    Open,

    /** On its way back to the bubble. */
    Closing,
}

/**
 * The springs a flight runs on (`docs/DESIGN_SYSTEM.md` §5.1): [spatial] for the photo both ways, [profile] in its
 * place for a profile picture ([profilePictureSpec]), [scrimIn] and [scrimOut] for the scrim and what fades with it.
 */
@Immutable
data class MediaFlightSpecs(
    val spatial: FiniteAnimationSpec<Float>,
    val scrimIn: FiniteAnimationSpec<Float>,
    val scrimOut: FiniteAnimationSpec<Float>,
    val profile: FiniteAnimationSpec<Float> = spatial,
) {
    /** These springs for a flight from and to [place]. */
    internal fun at(place: MediaFlightPlace): MediaFlightSpecs = if (place.isProfile) copy(spatial = profile) else this
}

/**
 * One media's way between its bubble and the viewer (`docs/adr/0053-media-viewer-flight.md`): a progress from the
 * bubble (0) to the viewer (1) on a spatial spring, the scrim's alpha beside it, and the finger's hold. Both ends are
 * asked for in every frame, so a bubble that scrolls or a window that resizes mid-flight is followed. Followers read
 * it in the draw phase ([frame], [scrim]); nothing composes for a flight.
 */
@Stable
class MediaFlight {
    private val progress = Animatable(0f)
    private val scrimAlpha = Animatable(0f)

    /** How far a throw across the way home has swung a profile picture out of it; none for a message's media. */
    private val bow = Animatable(Offset.Zero, Offset.VectorConverter)
    private var bubble: () -> MediaFlightEnd? = { null }
    private var viewer: () -> MediaFlightEnd? = { null }

    /** Counts the runs ([open], [close]): only the last one started may say where the flight is. */
    private var runs = 0

    internal val origins = MediaOrigins()

    /** The message areas of the conversations on screen: what is outside the last one, a flight passes under. */
    internal val viewports = SharedMediaViewports()

    /** The message area this flight passes under the edges of; null for a profile picture, which is in none. */
    internal val viewport: Rect? get() = if (carriesProfile) null else viewports.window

    private val carriesProfile: Boolean get() = away?.place?.isProfile == true

    /** What starts and ends this flight's runs, while a host shows it. */
    internal var driver: MediaFlightDriver? = null

    /** The viewer's page of the media that is [away], once it is laid out: where the flight ends. */
    internal var page: MediaFlightPageNode? = null

    var phase by mutableStateOf(MediaFlightPhase.Idle)
        private set

    /**
     * The chat and message whose media is away from its bubble, in flight or in the viewer: its bubble draws
     * nothing in the media's place until it has [landed]. Null while the viewer shows nothing.
     */
    var away by mutableStateOf<MediaFlightKey?>(null)

    /**
     * The picture the host's stand-in draws along the flight while no page does: the bubble's own decoded copy, set
     * before a flight opens and again at the landing; null while the viewer's page draws the media itself, and once
     * the flight has ended, so no decoded picture is held between flights.
     */
    var still by mutableStateOf<ImageBitmap?>(null)

    /** The finger's hold on the viewer's photo; a closing flight leaves from it. */
    var hold by mutableStateOf(MediaFlightHold.None)

    /**
     * Whether a closing media has reached its bubble once: from then the bubble's own picture flies ([still]) and the
     * viewer's page draws nothing more, until the flight rests or opens again.
     */
    internal var reached by mutableStateOf(false)
        private set

    /**
     * Whether the bubble draws its own media again, under the flight: from when a closing media has [reached] it, so
     * the spring's overshoot uncovers the same picture. Never for a profile picture, which would show double as it
     * bounces: its place stays empty until the flight rests.
     */
    val landed: Boolean get() = reached && !carriesProfile

    /** The scrim's alpha: the flight's own, less what the finger's [hold] takes of it. */
    val scrim: Float get() = scrimAlpha.value * hold.scrim

    /**
     * The alpha of what a bubble draws over its media as it rides on the flying media: the opposite of the flight's
     * own scrim, whatever the finger holds, until the flight ends; nothing while no media flies.
     */
    internal val ride: Float
        get() = if (phase == MediaFlightPhase.Idle || away == null) 0f else 1f - scrimAlpha.value

    /** The bubble's media of the message that is [away], while a bubble shows it. */
    internal val awayOrigin: MediaOriginNode? get() = away?.let { origins[it] }

    /**
     * Whether the viewer hides what is below it: always while no media is [away] (it came in as any overlay), else
     * only once the flight is open under a full scrim. Until then, and while the finger's [hold] takes of the
     * scrim, the screen below shows through the flight.
     */
    val coversBelow: Boolean by derivedStateOf { away == null || (phase == MediaFlightPhase.Open && scrim >= 1f) }

    /**
     * Whether a media on its way back has left the screen below uncovered: the scrim is gone, though the spring has
     * not come to rest. That screen is live again from then.
     */
    val uncovered: Boolean by derivedStateOf { phase == MediaFlightPhase.Closing && scrimAlpha.value <= 0f }

    /** Whether the viewer is where it rests: no media is [away], or its flight is open. */
    val arrived: Boolean get() = away == null || phase == MediaFlightPhase.Open

    /** The alpha of the viewer's controls: the scrim's while a media is [away], so they come in with it; else 1. */
    val fade: Float get() = if (away == null) 1f else scrim

    /**
     * Sends [key]'s media off to the viewer, in the caller's frame. False, and nothing changed, without
     * a host, without a bubble that shows that media, or with reduced motion: the viewer then comes in as any overlay.
     */
    fun depart(key: MediaFlightKey): Boolean = driver?.depart(key) == true

    /**
     * Sends the media that is away back to its bubble and calls [onLanded] in the frame it has landed. False, and the
     * flight just ends, without a bubble that shows it or with reduced motion.
     */
    fun land(onLanded: () -> Unit): Boolean = driver?.land(onLanded) == true

    /** Ends a flight that [depart] started where it is: the bubble draws its media again at once. */
    fun drop() {
        driver?.drop()
    }

    /**
     * Flies from [bubble] to [viewer] and returns at rest, [MediaFlightPhase.Open]. Without a bubble to leave from
     * there is no flight: the media is at the viewer at once and only the scrim fades in. Interrupted by a [close],
     * it leaves the flight to that close. It starts at the bubble from rest, and with [fromBubble] (another media's
     * way back cut short) whatever was flying; else it goes on from where the flight is.
     */
    suspend fun open(
        bubble: () -> MediaFlightEnd?,
        viewer: () -> MediaFlightEnd?,
        specs: MediaFlightSpecs,
        fromBubble: Boolean = false,
    ) {
        val run = ++runs
        val fromRest = fromBubble || phase == MediaFlightPhase.Idle
        this.bubble = bubble
        this.viewer = viewer
        reached = false
        if (fromRest || !carriesProfile) hold = MediaFlightHold.None
        phase = MediaFlightPhase.Opening
        untilInterrupted(run) {
            if (fromRest) {
                progress.snapTo(0f)
                bow.snapTo(Offset.Zero)
            }
            coroutineScope {
                launch { scrimAlpha.animateTo(1f, specs.scrimIn) }
                if (hold != MediaFlightHold.None) launch { letGo(specs.spatial) }
                swing(bow, specs.spatial, bow.velocity)
                val travel = travel
                if (travel == null) {
                    progress.snapTo(1f)
                } else {
                    progress.animateTo(1f, mediaFlightSpec(specs.spatial, travel))
                }
            }
        }
        // A scrim that a close took over ends without a word: the flight is that close's from then.
        if (run == runs) {
            phase = MediaFlightPhase.Open
            // No page came to take the still's place: the viewer shows what it has, and no bitmap is kept. A profile
            // picture stays, as its page may have to load a long list of photos up to it first.
            if (page == null && !carriesProfile) still = null
        }
    }

    /**
     * Flies back to the bubble, from where the finger holds the photo, and returns [MediaFlightPhase.Idle]. It starts
     * at the speed the flight has, so a close that interrupts an opening turns round without a jolt, plus the
     * velocity the finger let go at, up to what the spring takes without flying past the bubble ([maxThrow]), and
     * [initialVelocity] (in progress per second). A profile picture also takes the velocity across its way home, in a
     * bow ([thrownHome]). Without a bubble to land on only the scrim fades out. A flight that is not open has nothing
     * to close; interrupted by an [open], it leaves the flight to that opening.
     */
    suspend fun close(
        specs: MediaFlightSpecs,
        initialVelocity: Float = 0f,
    ) {
        if (phase == MediaFlightPhase.Idle) return
        val run = ++runs
        phase = MediaFlightPhase.Closing
        untilInterrupted(run) {
            coroutineScope {
                launch { scrimAlpha.animateTo(0f, specs.scrimOut) }
                val from = bubble()
                val to = viewer()?.held(hold)
                if (from == null || to == null) {
                    // Nothing flies: an opening that interrupts this fade leaves from the bubble.
                    progress.snapTo(0f)
                    bow.snapTo(Offset.Zero)
                } else {
                    val spring = mediaFlightSpec(specs.spatial, mediaFlightTravel(from, to))
                    val thrown =
                        if (carriesProfile) {
                            hold
                                .thrownHome(
                                    from,
                                    to,
                                    spring,
                                ).also { swing(bow, spring, bow.velocity + it.bow) }
                                .progress
                        } else {
                            hold.thrownTowards(from, to).coerceAtLeast(-maxThrow(spring))
                        }
                    progress.animateTo(0f, spring, progress.velocity + initialVelocity + thrown) {
                        if (value <= 0f && !reached) {
                            // From here the bubble's very picture flies, where it has one: the flight's last frames
                            // and the bubble, which draws its own again now or at rest, are the same pixels.
                            reached = true
                            away?.let(::originPicture)?.let { still = it }
                        }
                    }
                }
            }
        }
        if (run == runs) rest()
    }

    /**
     * Runs [flown], the frames of run [run]. Cancelled with no other run after it, the flight is at rest at the
     * bubble: a flight nobody runs any more is never left mid-way.
     */
    private suspend fun untilInterrupted(
        run: Int,
        flown: suspend () -> Unit,
    ) {
        try {
            flown()
        } catch (cancelled: CancellationException) {
            if (run == runs) withContext(NonCancellable) { rest() }
            throw cancelled
        }
    }

    /** At rest at the bubble with no scrim and no still: idle. */
    internal suspend fun rest() {
        progress.snapTo(0f)
        bow.snapTo(Offset.Zero)
        scrimAlpha.snapTo(0f)
        phase = MediaFlightPhase.Idle
        hold = MediaFlightHold.None
        reached = false
        still = null
    }

    /**
     * [key]'s media in its bubble as a flight's end, where it is now; null while no bubble shows it:
     * none is in the layout, or their screen is not placed (under an opaque overlay).
     */
    fun origin(key: MediaFlightKey): MediaFlightEnd? = origins[key]?.end()

    /** The picture the bubble of [key] is drawing; null while no bubble shows it or it has none yet. */
    fun originPicture(key: MediaFlightKey): ImageBitmap? = origins[key]?.picture()

    /**
     * Writes where the media is now into [into]; false when there is nothing to follow: no flight, or an end that is
     * not laid out. An open profile picture whose place is not on the screen still follows the finger.
     */
    internal fun frame(into: MediaFlightFrame): Boolean {
        val to = viewer()
        val from = bubble() ?: to?.takeIf { carriesProfile && phase == MediaFlightPhase.Open }?.held(hold)
        val flying = phase != MediaFlightPhase.Idle && from != null && to != null
        if (flying) {
            val held = to.held(hold)
            val least = if (carriesProfile) leastSizeProgress(from, held) else Float.NEGATIVE_INFINITY
            into.set(from, held, progress.value, least, bow.value)
        }
        return flying
    }

    /** How far the media flies between its ends as they are now, in pixels; null without both ends. */
    private val travel: Float?
        get() {
            val from = bubble()
            val to = viewer()
            return if (from != null && to != null) mediaFlightTravel(from, to.held(hold)) else null
        }
}
