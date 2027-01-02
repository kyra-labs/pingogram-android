package dev.kyralabs.pingogram.core.data.transcription

import android.os.Build
import android.speech.ModelDownloadListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import dev.kyralabs.pingogram.core.domain.model.LanguageDownload
import dev.kyralabs.pingogram.core.domain.model.TranscriptionLanguages
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executor
import kotlin.coroutines.resume

/** The recognizer's languages; null where it cannot tell, or does not answer. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal suspend fun SpeechRecognizer.languages(): TranscriptionLanguages? =
    withTimeoutOrNull(SUPPORT_TIMEOUT_MILLIS) {
        suspendCancellableCoroutine { continuation ->
            checkRecognitionSupport(
                recognitionIntent(language = null),
                DirectExecutor,
                object : RecognitionSupportCallback {
                    override fun onSupportResult(support: RecognitionSupport) {
                        continuation.resume(support.toLanguages())
                    }

                    override fun onError(error: Int) {
                        continuation.resume(null)
                    }
                },
            )
        }
    }

/**
 * Asks for the download of [language] and tells [news] how it goes until it ends, see `VoiceTranscriber.download`.
 * Android 13 tells nothing of a download: there it is only where [language] stands after the request.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal suspend fun SpeechRecognizer.download(
    language: String,
    news: SendChannel<LanguageDownload>,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        follow(language, news)
    } else {
        news.send(request(language))
    }
}

/**
 * Asks for the download of [language] and listens to it. Where [language] stands comes first: the listener may stay
 * silent, while Android asks the user or because it dropped the request.
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private suspend fun SpeechRecognizer.follow(
    language: String,
    news: SendChannel<LanguageDownload>,
) = coroutineScope {
    val heard = Channel<LanguageDownload?>(Channel.CONFLATED)
    triggerModelDownload(recognitionIntent(language), DirectExecutor, DownloadListener(heard))
    val standing =
        launch {
            val now = standing(language)
            news.send(now)
            if (now == LanguageDownload.Ready || now == LanguageDownload.Failed) heard.close()
        }
    for (download in heard) {
        standing.cancel()
        // A recognizer that can't report a download has not begun it either (RecognitionService's own answer).
        news.send(download ?: request(language))
    }
    standing.cancel()
}

/** Asks for the download of [language] without news of it; where it stands then. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private suspend fun SpeechRecognizer.request(language: String): LanguageDownload {
    triggerModelDownload(recognitionIntent(language))
    return standing(language)
}

/**
 * Where [language] stands. Asked right after a request, on the same recognizer, the answer also shows that the request
 * got there, as the recognizer takes both in order.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private suspend fun SpeechRecognizer.standing(language: String): LanguageDownload {
    val languages = languages()
    return when {
        languages == null -> LanguageDownload.Failed
        language in languages.ready -> LanguageDownload.Ready
        language in languages.pending -> LanguageDownload.Scheduled
        else -> LanguageDownload.Requested
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun RecognitionSupport.toLanguages() =
    TranscriptionLanguages(
        ready = installedOnDeviceLanguages.toImmutableList(),
        pending = pendingOnDeviceLanguages.toImmutableList(),
        notDownloaded =
            (supportedOnDeviceLanguages - installedOnDeviceLanguages.toSet() - pendingOnDeviceLanguages.toSet())
                .toImmutableList(),
    )

/**
 * Hands what Android tells of a download to [heard], closed with the last of it; null where it can't tell. A download
 * scheduled for later is the last of it too: Android then tells neither its end nor its failure.
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private class DownloadListener(
    private val heard: SendChannel<LanguageDownload?>,
) : ModelDownloadListener {
    override fun onProgress(completedPercent: Int) {
        heard.trySend(LanguageDownload.Downloading(completedPercent.coerceIn(0, WHOLE)))
    }

    override fun onSuccess() = end(LanguageDownload.Ready)

    override fun onScheduled() = end(LanguageDownload.Scheduled)

    override fun onError(error: Int) =
        end(LanguageDownload.Failed.takeIf { error != SpeechRecognizer.ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS })

    private fun end(last: LanguageDownload?) {
        heard.trySend(last)
        heard.close()
    }
}

/** Runs the recognizer's callbacks on the thread they come on. */
private object DirectExecutor : Executor {
    override fun execute(command: Runnable) = command.run()
}

/** How long the recognizer may take to list its languages. */
private const val SUPPORT_TIMEOUT_MILLIS = 10_000L

private const val WHOLE = 100
