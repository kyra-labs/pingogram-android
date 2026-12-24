package dev.kyralabs.pingogram.buildlogic

import java.io.EOFException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.Duration

/** A server answered a download with [status] instead of the file. */
internal class HttpStatusException(
    val status: Int,
    reason: String?,
) : IOException(listOfNotNull("HTTP $status", reason).joinToString(" "))

/** The wait before each new attempt: a minute in all, as long as Gradle tries a repository (gradle.properties). */
internal val DOWNLOAD_RETRY_WAITS: List<Duration> = listOf(5L, 15L, 40L).map(Duration::ofSeconds)

/**
 * Runs [download] again, after each of [DOWNLOAD_RETRY_WAITS], while it fails for a reason that can pass by itself
 * ([isTransient]). Any other failure is thrown at once, and so is the last one.
 */
internal fun retryTransientFailures(
    log: (String) -> Unit,
    sleep: (Duration) -> Unit,
    download: () -> Unit,
) {
    for (wait in DOWNLOAD_RETRY_WAITS) {
        try {
            return download()
        } catch (e: IOException) {
            if (!e.isTransient) throw e
            log("The download failed (${e.summary}). Trying again in ${wait.toSeconds()} seconds.")
            sleep(wait)
        }
    }
    download()
}

/**
 * Whether trying again can help: the server is overloaded or down (HTTP 429 and 5xx), or the connection timed out,
 * was refused or broke. TLS reports a broken connection as the cause of its own exception, so causes count too, while
 * a certificate that is not trusted has no such cause.
 */
internal val IOException.isTransient: Boolean
    get() =
        generateSequence<Throwable>(this) { it.cause }.any {
            when (it) {
                is HttpStatusException -> it.status == HTTP_TOO_MANY_REQUESTS || it.status in HTTP_SERVER_ERRORS
                is SocketTimeoutException, is SocketException, is UnknownHostException, is EOFException -> true
                else -> false
            }
        }

/** The failure in a few words; the class says what went wrong where the message is only a host name. */
internal val IOException.summary: String
    get() = if (this is HttpStatusException) message.orEmpty() else toString()

private const val HTTP_TOO_MANY_REQUESTS = 429
private val HTTP_SERVER_ERRORS = HttpURLConnection.HTTP_INTERNAL_ERROR..599
