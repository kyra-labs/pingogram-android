package dev.kyralabs.pingogram.feature.chat.ui.voice

import android.Manifest
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatEffect
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatStartedEffect
import dev.kyralabs.pingogram.feature.chat.ui.ChatViewModel
import dev.kyralabs.pingogram.feature.chat.ui.ChatViewModelHarness
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.FakeVideoNoteRecorder
import dev.kyralabs.pingogram.feature.chat.ui.composer.ChatBottomBar
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerText
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * A recording while its conversation moves to another place on screen, as when the phone turns, which stops it in the
 * one place, starts it in the other and takes the button from under the finger: the recording waits there, locked and
 * no longer running, for the user to send or delete it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class RecordingMovedTest : ChatViewModelHarness() {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testScope = TestScope()
    private lateinit var chat: ChatViewModel
    private val effects = mutableListOf<ChatEffect>()
    private var place by mutableIntStateOf(0)

    @Test
    fun `a held video message, its touch taken away first, waits to be sent`() {
        record(video = true)

        button(R.string.video_note_record).performTouchInput { cancel() }
        settle()
        place++
        settle()

        assertVideoWaits()
    }

    @Test
    fun `a held video message, the finger still down, waits to be sent`() {
        record(video = true)

        place++
        settle()

        assertVideoWaits()
    }

    @Test
    fun `a locked video message waits to be sent`() {
        record(video = true)
        lock(R.string.video_note_record)

        place++
        settle()

        assertVideoWaits()
    }

    @Test
    fun `a held voice message, its touch taken away first, waits to be sent`() {
        record(video = false)

        button(R.string.voice_record).performTouchInput { cancel() }
        settle()
        place++
        settle()

        assertVoiceWaits()
    }

    @Test
    fun `a held voice message, the finger still down, waits to be sent`() {
        record(video = false)

        place++
        settle()

        assertVoiceWaits()
    }

    @Test
    fun `a locked voice message waits to be sent`() {
        record(video = false)
        lock(R.string.voice_record)

        place++
        settle()

        assertVoiceWaits()
    }

    @Test
    fun `a video message held for too short to send, the finger still down, is thrown away`() {
        record(video = true, millis = SHORT_MILLIS)

        place++
        settle()

        assertThrownAway(videoNotes.discardedVideoNotes)
    }

    @Test
    fun `a voice message held for too short to send, the finger still down, is thrown away`() {
        record(video = false, millis = SHORT_MILLIS)

        place++
        settle()

        assertThrownAway(voiceNotes.discardedVoiceNotes)
    }

    @Test
    fun `a voice message held for too short to send, its touch taken away, is thrown away`() {
        record(video = false, millis = SHORT_MILLIS)

        button(R.string.voice_record).performTouchInput { cancel() }
        settle()

        assertThrownAway(voiceNotes.discardedVoiceNotes)
    }

    /** Holds the button of a conversation in the first place until it has recorded for [millis]. */
    private fun record(
        video: Boolean,
        millis: Long = RECORDED_MILLIS,
    ) {
        shadowOf(RuntimeEnvironment.getApplication() as Application)
            .grantPermissions(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        composerSettings.video.value = video
        chats.setChats(chat())
        messages.setHistory(PRIVATE_CHAT, history(message(1)))
        chat = with(testScope) { viewModel() }
        testScope.backgroundScope.launch { chat.effects.collect { effects += it } }
        composeRule.setContent { PingogramTheme(dynamicColor = false) { Places() } }
        settle()

        button(if (video) R.string.video_note_record else R.string.voice_record).performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(HOLD_TO_RECORD_MILLIS * 2)
        settle()
        testScope.advanceTimeBy(millis)
        settle()
        val recording = checkNotNull(chat.voiceRecording.value) { "Nothing records" }
        assertEquals("Held", false, recording.isLocked)
    }

    private fun lock(
        @StringRes button: Int,
    ) {
        button(button).performTouchInput {
            moveBy(Offset(0f, -height * 2f))
            up()
        }
        settle()
        assertEquals("Locked", true, chat.voiceRecording.value?.isLocked)
    }

    private fun assertVideoWaits() {
        val recording = checkNotNull(chat.voiceRecording.value) { "The recording is lost" }
        assertTrue("$recording", recording.isLocked && recording.video?.isStopped == true)
        assertEquals("stop:${FakeVideoNoteRecorder.THUMBNAIL}", camera.calls.last())
        assertEquals(emptyList<Any>(), videoNotes.sentVideoNotes)
        assertEquals(emptyList<Any>(), videoNotes.discardedVideoNotes)
        button(R.string.video_note_send).assertExists()
    }

    private fun assertVoiceWaits() {
        val recording = checkNotNull(chat.voiceRecording.value) { "The recording is lost" }
        assertTrue("$recording", recording.isLocked && recording.isPaused)
        assertEquals("pause", recorder.calls.last())
        assertEquals(emptyList<Any>(), voiceNotes.sentVoiceNotes)
        assertEquals(emptyList<Any>(), voiceNotes.discardedVoiceNotes)
        button(R.string.voice_send).assertExists()
    }

    /** Nothing records any more, its one file is [discarded], and nothing tells the user to hold the button. */
    private fun assertThrownAway(discarded: List<String>) {
        assertEquals(null, chat.voiceRecording.value)
        assertEquals(1, discarded.size)
        assertEquals(emptyList<Any>(), voiceNotes.sentVoiceNotes + videoNotes.sentVideoNotes)
        assertEquals(emptyList<ChatEffect>(), effects)
    }

    /** The conversation in one of two places, each with a lifecycle of its own, moved as [place] says. */
    @Composable
    private fun Places() {
        val conversation = remember { movableContentOf { Conversation() } }
        repeat(2) { index ->
            key(index) {
                val lifecycle = remember { ResumedLifecycle() }
                CompositionLocalProvider(LocalLifecycleOwner provides lifecycle) {
                    Box { if (index == place) conversation() }
                }
            }
        }
    }

    @Composable
    private fun Conversation() {
        ChatStartedEffect(chat)
        val recording by chat.voiceRecording.collectAsStateWithLifecycle()
        val mode by chat.recordMode.collectAsStateWithLifecycle()
        ChatBottomBar(
            composer = ComposerUiState.Available(canSchedule = true),
            text = ComposerText(),
            onSend = {},
            onFocusChanged = {},
            recording = recording,
            onVoiceEvent = chat::onEvent,
            recordMode = mode,
            onVideoNoteEvent = chat::onEvent,
        )
    }

    private fun button(
        @StringRes description: Int,
    ) = composeRule.onNodeWithContentDescription(
        RuntimeEnvironment.getApplication().getString(description),
        useUnmergedTree = true,
    )

    /** Lets the screen and the view model, whose state is made on the test's dispatcher, answer each other. */
    private fun settle() {
        repeat(ROUNDS) {
            testScope.runCurrent()
            composeRule.waitForIdle()
        }
    }

    private class ResumedLifecycle : LifecycleOwner {
        override val lifecycle: Lifecycle =
            LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
    }

    private companion object {
        const val RECORDED_MILLIS = 2_000L
        const val SHORT_MILLIS = 500L
        const val ROUNDS = 3
    }
}
