package dev.kyralabs.pingogram.core.data.transcription

import android.Manifest
import android.os.Bundle
import android.os.Looper
import android.speech.RecognitionSupport
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import dev.kyralabs.pingogram.core.domain.model.TranscriptionResult
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSpeechRecognizer

/**
 * [AndroidVoiceTranscriber] on Robolectric's speech recognizer: the language check and the transcript share one
 * recognizer, kept until the transcript comes, since destroying a recognizer cancels another one's new session.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidVoiceTranscriberTest {
    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        shadowOf(context).grantPermissions(Manifest.permission.RECORD_AUDIO)
    }

    @Test
    fun `checks the languages and transcribes with one recognizer`() =
        runTest {
            val result = transcribe(language = null)
            val recognizer = ShadowSpeechRecognizer.getLatestSpeechRecognizer()
            tellReady("en-US")

            assertSame(recognizer, ShadowSpeechRecognizer.getLatestSpeechRecognizer())
            assertFalse(recognizer.shadow.isDestroyed)

            recognizer.shadow.triggerOnResults(
                Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf("hello")) },
            )
            settle()

            assertEquals(TranscriptionResult.Recognized("hello", "en-US"), result.await())
            assertTrue(recognizer.shadow.isDestroyed)
        }

    @Test
    fun `transcribes in the language asked for`() =
        runTest {
            transcribe(language = "hi-IN")
            tellReady("en-US", "hi-IN")

            assertEquals("hi-IN", languageHeard())
        }

    @Test
    fun `a language asked for that is gone makes way for one of the user's`() =
        runTest {
            transcribe(language = "ta-IN")
            tellReady("hi-IN", "en-US")

            assertEquals("en-US", languageHeard())
        }

    private fun TestScope.transcribe(language: String?): Deferred<TranscriptionResult> {
        val transcriber =
            AndroidVoiceTranscriber(context, StandardTestDispatcher(testScheduler)) { _, output ->
                output.close()
                true
            }
        // In the background scope, so a failed assertion ends the test instead of waiting for the main thread.
        val result = backgroundScope.async { transcriber.transcribe("voice.ogg", durationSeconds = 3, language) }
        settle()
        return result
    }

    /** The recognizer answers that [languages] are ready. */
    private fun TestScope.tellReady(vararg languages: String) {
        ShadowSpeechRecognizer.getLatestSpeechRecognizer().shadow.triggerSupportResult(
            RecognitionSupport.Builder().setInstalledOnDeviceLanguages(languages.toList()).build(),
        )
        settle()
    }

    private fun languageHeard(): String? =
        ShadowSpeechRecognizer
            .getLatestSpeechRecognizer()
            .shadow.lastRecognizerIntent
            .getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)

    /** Runs the work waiting on the test dispatcher and on the main thread, where the recognizer is used. */
    private fun TestScope.settle() {
        repeat(SETTLE_ROUNDS) {
            runCurrent()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private val SpeechRecognizer.shadow: ShadowSpeechRecognizer get() = Shadow.extract(this)

    private companion object {
        const val SETTLE_ROUNDS = 3
    }
}
