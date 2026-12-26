package dev.kyralabs.pingogram.feature.chat.ui.privacy

import android.graphics.SurfaceTexture
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.ui.privacy.LocalPrivacyScreen
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.content.LocalVideoNoteSurface
import dev.kyralabs.pingogram.feature.chat.ui.content.Playback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyOtherKindsFixtures as Fixtures

/**
 * A hidden round video plays unseen (`REQUIREMENTS.md` FR-X25): the player is given no surface to draw on until the row
 * is shown, however playback reached it. Robolectric never makes a `TextureView`'s texture, so the test hands each one
 * a texture itself.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PrivacyScreenRoundVideoTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val nodes by lazy { PrivacyRowNodes(composeRule) }
    private val surfaces = mutableListOf<Surface?>()
    private var playback by mutableStateOf(Playback.Stopped)
    private var composed by mutableStateOf(true)

    private val playing = Playback(isPlaying = true, progress = { 0f })

    @Test
    fun `playback that moves to a hidden round video by itself gives it no surface`() {
        show()

        playback = playing
        composeRule.waitForIdle()

        assertNoSurface()
    }

    @Test
    fun `a hidden round video that leaves and comes back while playing still has no surface`() {
        playback = playing
        show()
        assertNoSurface()

        composed = false
        composeRule.waitForIdle()
        composed = true
        composeRule.waitForIdle()

        assertNoSurface()
    }

    @Test
    fun `once shown, a playing round video gets its surface`() {
        playback = playing
        show()

        nodes.show(nodes.string(R.string.chat_privacy_show))
        deliverTextures()

        assertEquals("texture views", 1, nodes.textureViews().size)
        assertEquals("surfaces given", 1, surfaces.size)
        assertNotNull(surfaces.single())
    }

    @Test
    fun `a shown round video that scrolls away and back is hidden again, without a surface`() {
        playback = playing
        show()
        nodes.show(nodes.string(R.string.chat_privacy_show))

        composed = false
        composeRule.waitForIdle()
        surfaces.clear()
        composed = true
        composeRule.waitForIdle()

        assertEquals("hidden", true, nodes.isHidden())
        assertNoSurface()
    }

    private fun show() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(
                    LocalPrivacyScreen provides true,
                    LocalVideoNoteSurface provides { surfaces += it },
                ) {
                    PrivacyKindsRows(listOfNotNull(Fixtures.videoNote().takeIf { composed }), playback = playback)
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun deliverTextures() {
        composeRule.runOnIdle {
            nodes.textureViews().forEach {
                it.surfaceTextureListener?.onSurfaceTextureAvailable(SurfaceTexture(0), SIDE, SIDE)
            }
        }
        composeRule.waitForIdle()
    }

    private fun assertNoSurface() {
        deliverTextures()
        assertEquals("texture views", 0, nodes.textureViews().size)
        assertEquals("surfaces given", emptyList<Surface?>(), surfaces)
    }

    private companion object {
        const val SIDE = 100
    }
}
