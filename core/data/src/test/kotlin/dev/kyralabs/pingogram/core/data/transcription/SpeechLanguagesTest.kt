package dev.kyralabs.pingogram.core.data.transcription

import android.os.Looper
import android.os.Message
import android.speech.ModelDownloadListener
import android.speech.RecognitionSupport
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import dev.kyralabs.pingogram.core.domain.model.LanguageDownload
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
import org.robolectric.util.ReflectionHelpers
import java.time.Duration
import java.util.Queue

/**
 * Downloading a speech language with [AndroidVoiceTranscriber], on Android 13, which tells nothing of a download, and
 * from Android 14 on, which may tell: what the user is told, and how long the recognizer is kept.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SpeechLanguagesTest {
    private val news = mutableListOf<LanguageDownload>()

    private val recognizer get() = ShadowSpeechRecognizer.getLatestSpeechRecognizer()
    private val shadow: ShadowSpeechRecognizer get() = Shadow.extract(recognizer)

    /** The listener handed over with the request, which waits for a service there is none of in a test. */
    private val listener: ModelDownloadListener
        get() {
            val requests = ReflectionHelpers.getField<Queue<Message>>(recognizer, "mPendingTasks")
            return ReflectionHelpers.getField(requests.single().obj, "mModelDownloadListener")
        }

    @Before
    fun setUp() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
    }

    @Test
    @Config(sdk = [33])
    fun `on Android 13 the languages asked after the request tell that it got there`() =
        runTest {
            val download = download()

            assertEquals(HINDI, shadow.latestModelDownloadIntent?.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
            assertFalse(shadow.isDestroyed)
            answer(pending = listOf(HINDI))

            assertEndedWith(download, LanguageDownload.Scheduled)
        }

    @Test
    @Config(sdk = [33])
    fun `on Android 13 a request that changes nothing stays a request`() =
        runTest {
            val download = download()
            answer(supported = listOf(HINDI))

            assertEndedWith(download, LanguageDownload.Requested)
        }

    @Test
    @Config(sdk = [33, 34])
    fun `a recognizer that does not answer failed`() =
        runTest {
            val download = download()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(11))
            settle()

            assertEndedWith(download, LanguageDownload.Failed)
        }

    @Test
    @Config(sdk = [34])
    fun `the recognizer is kept while it tells how far the download is`() =
        runTest {
            val download = download()
            answer(pending = listOf(HINDI))
            tell { onProgress(40) }
            tell { onProgress(101) }

            assertFalse(shadow.isDestroyed)
            assertTrue(download.isActive)

            tell { onSuccess() }

            assertEndedWith(
                download,
                LanguageDownload.Scheduled,
                LanguageDownload.Downloading(percent = 40),
                LanguageDownload.Downloading(percent = 100),
                LanguageDownload.Ready,
            )
        }

    @Test
    @Config(sdk = [34])
    fun `a recognizer that says nothing yet is listened to further`() =
        runTest {
            val download = download()
            answer(supported = listOf(HINDI))

            assertEquals(listOf(LanguageDownload.Requested), news)
            assertTrue(download.isActive)

            tell { onProgress(3) }

            assertEquals(LanguageDownload.Downloading(percent = 3), news.last())
        }

    @Test
    @Config(sdk = [34])
    fun `what the recognizer tells first counts, not where the language stood`() =
        runTest {
            download()
            tell { onProgress(3) }
            answer(supported = listOf(HINDI))

            assertEquals(listOf(LanguageDownload.Downloading(percent = 3)), news)
        }

    @Test
    @Config(sdk = [34])
    fun `a recognizer that can't report a download is asked again without a listener`() =
        runTest {
            val download = download()
            assertNull(shadow.latestModelDownloadIntent)

            tell { onError(SpeechRecognizer.ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS) }

            assertEquals(HINDI, shadow.latestModelDownloadIntent?.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
            assertFalse(shadow.isDestroyed)
            answer(pending = listOf(HINDI))

            assertEndedWith(download, LanguageDownload.Scheduled)
        }

    @Test
    @Config(sdk = [34])
    fun `a download only scheduled ends the news`() =
        runTest {
            val download = download()
            tell { onScheduled() }

            assertEndedWith(download, LanguageDownload.Scheduled)
        }

    @Test
    @Config(sdk = [34])
    fun `a download put off in the middle is only scheduled`() =
        runTest {
            val download = download()
            tell { onProgress(40) }
            tell { onScheduled() }

            assertEndedWith(download, LanguageDownload.Downloading(percent = 40), LanguageDownload.Scheduled)
        }

    @Test
    @Config(sdk = [34])
    fun `a recognizer that can't report a download, and then does not answer, failed`() =
        runTest {
            val download = download()
            tell { onError(SpeechRecognizer.ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS) }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(11))
            settle()

            assertEndedWith(download, LanguageDownload.Failed)
        }

    @Test
    @Config(sdk = [34])
    fun `a download that breaks off failed`() =
        runTest {
            val download = download()
            tell { onProgress(40) }
            tell { onError(SpeechRecognizer.ERROR_NETWORK) }

            assertEndedWith(download, LanguageDownload.Downloading(percent = 40), LanguageDownload.Failed)
        }

    @Test
    @Config(sdk = [34])
    fun `a language that arrived since is ready as soon as Android is asked`() =
        runTest {
            val download = download()
            tell { onSuccess() }

            assertEndedWith(download, LanguageDownload.Ready)
        }

    @Test
    @Config(sdk = [34])
    fun `a language that is there already is ready`() =
        runTest {
            val download = download()
            answer(installed = listOf(HINDI))

            assertEndedWith(download, LanguageDownload.Ready)
        }

    @Test
    @Config(sdk = [34])
    fun `the recognizer goes once nobody listens`() =
        runTest {
            val download = download()
            tell { onProgress(40) }

            download.cancel()
            settle()

            assertTrue(shadow.isDestroyed)
        }

    @Test
    @Config(sdk = [34])
    fun `without a recognizer on the device nothing is asked`() =
        runTest {
            ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(false)

            download()

            assertEquals(listOf(LanguageDownload.Failed), news)
            assertNull(recognizer)
        }

    /** Asks for Hindi and collects its [news] until they end. */
    private fun TestScope.download(): Job {
        val io = StandardTestDispatcher(testScheduler)
        val transcriber = AndroidVoiceTranscriber(RuntimeEnvironment.getApplication(), io) { _, _ -> true }
        return backgroundScope.launch { transcriber.download(HINDI).collect(news::add) }.also { settle() }
    }

    private fun TestScope.answer(
        installed: List<String> = emptyList(),
        pending: List<String> = emptyList(),
        supported: List<String> = emptyList(),
    ) {
        shadow.triggerSupportResult(
            RecognitionSupport
                .Builder()
                .setInstalledOnDeviceLanguages(installed)
                .setPendingOnDeviceLanguages(pending)
                .setSupportedOnDeviceLanguages(supported)
                .build(),
        )
        settle()
    }

    private fun TestScope.tell(event: ModelDownloadListener.() -> Unit) {
        listener.event()
        settle()
    }

    /** [download] told [told] and no more, and gave its recognizer back. */
    private fun assertEndedWith(
        download: Job,
        vararg told: LanguageDownload,
    ) {
        assertEquals(told.toList(), news)
        assertTrue(download.isCompleted)
        assertTrue(shadow.isDestroyed)
    }

    /** Runs the work waiting on the test dispatcher and on the main thread, where the recognizer is used. */
    private fun TestScope.settle() {
        repeat(SETTLE_ROUNDS) {
            runCurrent()
            shadowOf(Looper.getMainLooper()).idle()
        }
        runCurrent()
    }

    private companion object {
        const val HINDI = "hi-IN"
        const val SETTLE_ROUNDS = 3
    }
}
