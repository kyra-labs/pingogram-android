package dev.kyralabs.pingogram.feature.chat.ui.gif

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.ui.transition.LocalCoverEntering
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatTransfers
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [rememberChatGifs]: the conversation's [ChatGifs] is the same instance from its first frame, so the static local
 * holding it never changes, and its GIFs are set up only once the pane's way in has ended.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatGifsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var finds = 0
    private val lookup =
        GifDecoderLookup { HardwareDecoder(name = "c2.test.avc.decoder", instances = 6).also { finds++ } }

    @Test
    fun `the same holder from the first frame, its GIFs set up once the way in has ended`() {
        var entering by mutableStateOf(true)
        val composed = mutableListOf<ChatGifs>()
        composeRule.setContent {
            CompositionLocalProvider(LocalCoverEntering provides { entering }) {
                val gifs = rememberChatGifs(rememberLazyListState(), ChatTransfers.None, lookup)
                SideEffect { composed += gifs }
            }
        }
        composeRule.waitForIdle()
        val whileEntering = composed.last().gifs
        val findsWhileEntering = finds

        entering = false
        Snapshot.sendApplyNotifications()
        composeRule.waitUntil(timeoutMillis = 5_000) { composed.last().gifs != null }

        assertNull(whileEntering)
        assertEquals(0, findsWhileEntering)
        assertNotNull(composed.last().gifs)
        assertEquals(1, finds)
        assertTrue("the holder changed: $composed", composed.all { it === composed.first() })
    }
}
