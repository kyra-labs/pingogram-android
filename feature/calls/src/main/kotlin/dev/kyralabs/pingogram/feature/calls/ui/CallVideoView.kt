package dev.kyralabs.pingogram.feature.calls.ui

import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.kyralabs.pingogram.feature.calls.engine.CallTrace
import dev.kyralabs.pingogram.feature.calls.engine.FrameRateCounter
import dev.kyralabs.pingogram.feature.calls.engine.VideoFrameSink
import org.webrtc.EglBase
import org.webrtc.EglRenderer
import org.webrtc.GlRectDrawer
import org.webrtc.JavaI420Buffer
import org.webrtc.VideoFrame
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * A call's video (`docs/adr/0019-video-and-group-calls-scope.md`): WebRTC's [EglRenderer], which the engine's AAR
 * bundles, drawing on its own thread into a [TextureView], which Compose clips like any view (a `SurfaceView` would
 * keep square corners). It fills its bounds, cropping the frames to them, [mirror]ed for the front camera's self-view;
 * with [fit] (a shared screen, `docs/adr/0026-screen-sharing.md`) it takes the frames' shape instead, centred in its
 * bounds, so nothing of the screen is cut off.
 *
 * [onSink] gets the renderer as the [VideoFrameSink] the engine hands frames to while the screen is started, and null
 * when it stops or the view leaves, unless another view of the same [name] on the same screen took the sink since:
 * while a layout crossfades into another (`docs/DESIGN_SYSTEM.md` §5.1), both show the same video for a moment, and
 * the one leaving must not take the sink from the one coming.
 */
@Composable
internal fun CallVideoView(
    name: String,
    mirror: Boolean,
    onSink: (VideoFrameSink?) -> Unit,
    modifier: Modifier = Modifier,
    fit: Boolean = false,
    createRenderer: (String) -> CallVideoRenderer = ::TextureRenderer,
) {
    val renderer = remember(name) { createRenderer(name) }
    DisposableEffect(renderer) { onDispose(renderer::release) }
    // Only while the screen is started: a call screen in the background (picture-in-picture aside) draws nothing, and
    // without a remote sink the engine does not even receive the other side's video.
    val owner = SinkOwner(LocalContext.current, name)
    LifecycleStartEffect(renderer, owner) {
        SinkOwners.take(owner, renderer)
        onSink(renderer)
        onStopOrDispose { if (SinkOwners.release(owner, renderer)) onSink(null) }
    }
    val aspect = if (fit) renderer.frameAspect else 0f
    // Switching slots (e.g. Self -> Remote on answer) creates a new renderer, so recreate the TextureView to attach.
    key(renderer) {
        AndroidView(
            factory = { context -> TextureView(context).apply { surfaceTextureListener = renderer.surface } },
            update = { renderer.setMirror(mirror) },
            modifier = if (aspect > 0f) modifier.wrapContentSize().aspectRatio(aspect) else modifier,
        )
    }
}

/** Per-view renderer driving a [TextureView] surface and accepting decoded video frames. */
internal interface CallVideoRenderer : VideoFrameSink {
    val surface: TextureView.SurfaceTextureListener
    val frameAspect: Float

    fun setMirror(mirror: Boolean)

    fun release()
}

/** A video's place on one screen (its activity): views of the same [name] there feed the same sink. */
private data class SinkOwner(
    val screen: Any,
    val name: String,
)

/**
 * Which renderer of each [SinkOwner] holds its sink, so a view that leaves gives the sink back only if it still holds
 * it. Read and written on the main thread, in effects.
 */
private object SinkOwners {
    private val holders = HashMap<SinkOwner, CallVideoRenderer>()

    fun take(
        owner: SinkOwner,
        renderer: CallVideoRenderer,
    ) {
        holders[owner] = renderer
    }

    /** True if [renderer] held [owner]'s sink, which it now gives back. */
    fun release(
        owner: SinkOwner,
        renderer: CallVideoRenderer,
    ): Boolean {
        if (holders[owner] !== renderer) return false
        holders.remove(owner)
        return true
    }
}

/** One EGL context for every renderer of the process, made with the first. */
private object CallEgl {
    val context: EglBase.Context by lazy { EglBase.create().eglBaseContext }
}

/**
 * Takes the engine's packed I420 frames on its threads and hands them to [EglRenderer]: each is copied into a direct
 * buffer from a small pool (a buffer returns once the renderer drew or dropped its frame), as WebRTC's frames hold
 * their planes in direct buffers. The renderer is set up, given its [surface] and taken down off the main thread
 * ([RendererSetup]); frames that come before it is set up are dropped, their buffers back in the pool.
 */
private class TextureRenderer(
    name: String,
) : CallVideoRenderer {
    private val renderer = EglRenderer(name)

    /** Its view's surface, and its setting up and taking down. */
    override val surface = RendererSetup(EglSurfaceRenderer(renderer))
    private val pool = ConcurrentLinkedQueue<ByteBuffer>()
    private val frameRate = FrameRateCounter(name)

    /** The frames' width over height as shown (rotation applied), 0 before the first; written only when it changes. */
    private val aspect = mutableFloatStateOf(0f)

    override val frameAspect: Float get() = aspect.floatValue

    override fun onFrame(
        i420: ByteArray,
        width: Int,
        height: Int,
        rotationDegrees: Int,
    ) = CallTrace.section(CallTrace.FRAME_COPY) {
        val chromaWidth = (width + 1) / 2
        val lumaSize = width * height
        val chromaSize = chromaWidth * ((height + 1) / 2)
        if (i420.size < lumaSize + chromaSize * 2) return@section
        val buffer = obtain(i420.size)
        buffer.put(i420).rewind()
        val planes =
            JavaI420Buffer.wrap(
                width,
                height,
                buffer.plane(0, lumaSize),
                width,
                buffer.plane(lumaSize, chromaSize),
                chromaWidth,
                buffer.plane(lumaSize + chromaSize, chromaSize),
                chromaWidth,
            ) { pool.offer(buffer) }
        val nextAspect =
            if (rotationDegrees % HALF_TURN == 0) width.toFloat() / height else height.toFloat() / width
        if (aspect.floatValue != nextAspect) aspect.floatValue = nextAspect
        val now = System.nanoTime()
        val frame = VideoFrame(planes, rotationDegrees, now)
        renderer.onFrame(frame)
        frame.release()
        frameRate.onFrame(now)
    }

    /** A pooled buffer of [size] bytes, cleared; buffers of another size (the video's size changed) are dropped. */
    private fun obtain(size: Int): ByteBuffer {
        while (true) {
            val pooled = pool.poll() ?: return ByteBuffer.allocateDirect(size)
            if (pooled.capacity() == size) return pooled.apply { clear() }
        }
    }

    private fun ByteBuffer.plane(
        offset: Int,
        size: Int,
    ): ByteBuffer =
        duplicate()
            .apply {
                position(offset)
                limit(offset + size)
            }.slice()

    override fun setMirror(mirror: Boolean) = surface.setMirror(mirror)

    override fun release() = surface.release()
}

/** WebRTC's [EglRenderer] as [RendererSetup] drives it, drawing with the process's one EGL context ([CallEgl]). */
private class EglSurfaceRenderer(
    private val renderer: EglRenderer,
) : SurfaceRenderer {
    override fun setUp() = renderer.init(CallEgl.context, EglBase.CONFIG_PLAIN, GlRectDrawer())

    override fun attach(surface: SurfaceTexture) = renderer.createEglSurface(surface)

    override fun detach(done: Runnable) = renderer.releaseEglSurface(done)

    override fun setAspectRatio(ratio: Float) = renderer.setLayoutAspectRatio(ratio)

    override fun setMirror(mirror: Boolean) = renderer.setMirror(mirror)

    override fun release() = renderer.release()
}

private const val HALF_TURN = 180
