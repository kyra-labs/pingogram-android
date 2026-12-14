package dev.kyralabs.pingogram.feature.calls.ui

import android.content.ComponentName
import android.graphics.SurfaceTexture
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.Executor

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class CallVideoViewTest {
    @get:Rule(order = 0)
    val activityRegistration =
        object : ExternalResource() {
            override fun before() {
                val application = RuntimeEnvironment.getApplication()
                shadowOf(application.packageManager)
                    .addActivityIfNotPresent(ComponentName(application, ComponentActivity::class.java))
            }
        }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `switching slots recreates TextureView and attaches the new renderer`() {
        var slot by mutableStateOf("Self")
        val renderers = LinkedHashMap<String, FakeCallVideoRenderer>()

        composeRule.setContent {
            CallVideoView(
                name = slot,
                mirror = slot == "Self",
                onSink = {},
                createRenderer = { name -> renderers.getOrPut(name) { FakeCallVideoRenderer() } },
            )
        }
        composeRule.waitForIdle()

        val selfRenderer = renderers["Self"]
        assertNotNull(selfRenderer)
        val firstView = findTextureView(composeRule.activity.window.decorView)
        assertNotNull(firstView)
        assertSame(selfRenderer!!.surface, firstView!!.surfaceTextureListener)
        firstView.surfaceTextureListener!!.onSurfaceTextureAvailable(
            SurfaceTexture(TEXTURE_FIRST),
            VIEW_SIZE,
            VIEW_SIZE,
        )
        assertTrue("attach" in selfRenderer.steps)

        slot = "Remote"
        composeRule.waitForIdle()

        val remoteRenderer = renderers["Remote"]
        assertNotNull(remoteRenderer)
        val secondView = findTextureView(composeRule.activity.window.decorView)
        assertNotNull(secondView)
        assertNotSame(firstView, secondView)
        assertSame(remoteRenderer!!.surface, secondView!!.surfaceTextureListener)
        secondView.surfaceTextureListener!!.onSurfaceTextureAvailable(
            SurfaceTexture(TEXTURE_SECOND),
            VIEW_SIZE,
            VIEW_SIZE,
        )
        assertTrue("attach" in remoteRenderer.steps)
        assertTrue("release" in selfRenderer.steps)
    }

    private fun findTextureView(view: View): TextureView? =
        when (view) {
            is TextureView -> view
            is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findTextureView(view.getChildAt(it)) }
            else -> null
        }

    private class FakeCallVideoRenderer : CallVideoRenderer {
        val steps = mutableListOf<String>()
        private val surfaceRenderer =
            object : SurfaceRenderer {
                override fun setUp() {
                    steps += "set up"
                }

                override fun attach(surface: SurfaceTexture) {
                    steps += "attach"
                }

                override fun detach(done: Runnable) {
                    steps += "detach"
                    done.run()
                }

                override fun setAspectRatio(ratio: Float) {
                    steps += "aspect"
                }

                override fun setMirror(mirror: Boolean) {
                    steps += "mirror"
                }

                override fun release() {
                    steps += "release"
                }
            }

        override val surface = RendererSetup(surfaceRenderer, Executor(Runnable::run))
        override val frameAspect: Float = 0f

        override fun onFrame(
            i420: ByteArray,
            width: Int,
            height: Int,
            rotationDegrees: Int,
        ) = Unit

        override fun setMirror(mirror: Boolean) = surface.setMirror(mirror)

        override fun release() = surface.release()
    }
}

private const val TEXTURE_FIRST = 1
private const val TEXTURE_SECOND = 2
private const val VIEW_SIZE = 100
