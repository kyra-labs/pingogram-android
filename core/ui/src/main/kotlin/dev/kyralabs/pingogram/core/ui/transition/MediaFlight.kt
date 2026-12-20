package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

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
 * The motion scheme's springs a flight runs on (`docs/DESIGN_SYSTEM.md` §5.1): [spatial] for the photo both ways,
 * [scrimIn] and [scrimOut] for the scrim and what fades with it.
 */
@Immutable
data class MediaFlightSpecs(
    val spatial: FiniteAnimationSpec<Float>,
    val scrimIn: FiniteAnimationSpec<Float>,
    val scrimOut: FiniteAnimationSpec<Float>,
)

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
    private var bubble: () -> MediaFlightEnd? = { null }
    private var viewer: () -> MediaFlightEnd? = { null }

    internal val origins = MediaOrigins()

    /** The message areas of the conversations on screen: what is outside the last one, a flight passes under. */
    internal val viewports = SharedMediaViewports()

    /** What starts and ends this flight's runs, while a host shows it. */
    internal var driver: MediaFlightDriver? = null

    /** The viewer's page of the media that is [away], once it is laid out: where the flight ends. */
    internal var page: MediaFlightPageNode? = null

    var phase by mutableStateOf(MediaFlightPhase.Idle)
        private set

    /**
     * The message whose media is away from its bubble, in flight or in the viewer: its bubble draws nothing in the
     * media's place until it has [landed]. Null while the viewer shows nothing.
     */
    var away by mutableStateOf<Long?>(null)

    /**
     * The picture the host's stand-in draws along the flight while no page does: the bubble's own decoded copy, set
     * before a flight opens and again at the landing; null while the viewer's page draws the media itself.
     */
    var still by mutableStateOf<ImageBitmap?>(null)

    /** The finger's hold on the viewer's photo; a closing flight leaves from it. */
    var hold by mutableStateOf(MediaFlightHold.None)

    /**
     * Whether a closing media has reached its bubble: from then the bubble draws its own media again under the
     * flight, so the spring's overshoot uncovers the same picture.
     */
    var landed by mutableStateOf(false)
        private set

    /** The scrim's alpha: the flight's own, less what the finger's [hold] takes of it. */
    val scrim: Float get() = scrimAlpha.value * hold.scrim

    /**
     * The alpha of what a bubble draws over its media as it rides on the flying media: the opposite of the flight's
     * own scrim, whatever the finger holds; nothing while no media flies or once it has landed.
     */
    internal val ride: Float
        get() = if (phase == MediaFlightPhase.Idle || away == null || landed) 0f else 1f - scrimAlpha.value

    /** The bubble's media of the message that is [away], while a bubble shows it. */
    internal val awayOrigin: MediaOriginNode? get() = away?.let { origins[it] }

    /** The alpha of the viewer's controls: the scrim's while a media is [away], so they come in with it; else 1. */
    val fade: Float get() = if (away == null) 1f else scrim

    /**
     * Sends message [messageId]'s media off to the viewer, in the caller's frame. False, and nothing changed, without
     * a host, without a bubble that shows that media, or with reduced motion: the viewer then comes in as any overlay.
     */
    fun depart(messageId: Long): Boolean = driver?.depart(messageId) == true

    /**
     * Sends the media that is away back to its bubble and calls [onLanded] in the frame it has landed. False, and the
     * flight just ends, without a bubble that shows it or with reduced motion.
     */
    fun land(onLanded: () -> Unit): Boolean = driver?.land(onLanded) == true

    /** Ends a flight that [depart] started where it is: the bubble draws its media again at once. */
    fun drop() {
        driver?.drop()
    }

    /** Back to idle at the bubble, with no scrim. */
    internal suspend fun reset() {
        progress.snapTo(0f)
        scrimAlpha.snapTo(0f)
        phase = MediaFlightPhase.Idle
        hold = MediaFlightHold.None
        landed = false
    }

    /**
     * Flies from [bubble] to [viewer] and returns at rest, [MediaFlightPhase.Open]. Without a bubble to leave from
     * there is no flight: the media is at the viewer at once and only the scrim fades in.
     */
    suspend fun open(
        bubble: () -> MediaFlightEnd?,
        viewer: () -> MediaFlightEnd?,
        specs: MediaFlightSpecs,
    ) {
        this.bubble = bubble
        this.viewer = viewer
        landed = false
        hold = MediaFlightHold.None
        phase = MediaFlightPhase.Opening
        coroutineScope {
            launch { scrimAlpha.animateTo(1f, specs.scrimIn) }
            val travel = travel()
            if (travel == null) progress.snapTo(1f) else progress.animateTo(1f, mediaFlightSpec(specs.spatial, travel))
        }
        phase = MediaFlightPhase.Open
    }

    /**
     * Flies back to the bubble, from where the finger holds the photo and with the velocity it let go at, added to
     * [initialVelocity] (in progress per second), and returns [MediaFlightPhase.Idle]. Without a bubble to land on
     * only the scrim fades out. A flight that is not open has nothing to close.
     */
    suspend fun close(
        specs: MediaFlightSpecs,
        initialVelocity: Float = 0f,
    ) {
        if (phase == MediaFlightPhase.Idle) return
        phase = MediaFlightPhase.Closing
        coroutineScope {
            launch { scrimAlpha.animateTo(0f, specs.scrimOut) }
            val from = bubble()
            val to = viewer()?.held(hold)
            if (from != null && to != null) {
                val spec = mediaFlightSpec(specs.spatial, mediaFlightTravel(from, to))
                progress.animateTo(0f, spec, initialVelocity + hold.thrownTowards(from, to)) {
                    if (value <= 0f && !landed) {
                        // From here the bubble's very picture flies, where it has one: the flight's last frames and
                        // the bubble, which draws its own again, are the same pixels.
                        landed = true
                        away?.let(::originPicture)?.let { still = it }
                    }
                }
            }
        }
        progress.snapTo(0f)
        phase = MediaFlightPhase.Idle
        hold = MediaFlightHold.None
        landed = false
    }

    /** Message [messageId]'s media in its bubble as a flight's end, where it is now; null while no bubble shows it. */
    fun origin(messageId: Long): MediaFlightEnd? = origins[messageId]?.end()

    /** The picture message [messageId]'s bubble is drawing; null while no bubble shows it or it has none yet. */
    fun originPicture(messageId: Long): ImageBitmap? = origins[messageId]?.picture()

    /**
     * Writes where the media is now into [into]; false when there is nothing to follow: no flight, or an end that is
     * not laid out.
     */
    internal fun frame(into: MediaFlightFrame): Boolean {
        val from = bubble()
        val to = viewer()
        val flying = phase != MediaFlightPhase.Idle && from != null && to != null
        if (flying) into.set(from, to.held(hold), progress.value)
        return flying
    }

    private fun travel(): Float? {
        val from = bubble()
        val to = viewer()
        return if (from != null && to != null) mediaFlightTravel(from, to.held(hold)) else null
    }
}
