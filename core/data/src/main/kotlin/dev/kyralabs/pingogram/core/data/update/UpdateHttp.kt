package dev.kyralabs.pingogram.core.data.update

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection
import kotlin.time.Duration.Companion.seconds

/**
 * The updater's requests, with Android's own `HttpURLConnection`, no library: 10 s timeouts, no cookies and no ids.
 * The `User-Agent` is "Pingogram" alone, as Android's default names the Android version and the phone model. Redirects
 * are followed here, not by the connection, so none leads anywhere but where [addresses] allows.
 */
internal class UpdateHttp(
    private val addresses: UpdateAddresses,
    /** Opens the connection to an address; tests pass their own. */
    private val open: (URL) -> URLConnection = URL::openConnection,
) {
    /**
     * Gets [url] with [headers] and hands the answer, which is no redirect, to [read]; the connection is closed after.
     * Blocks, so only off the main thread.
     *
     * @throws IOException without a connection, or for an address or a redirect that is not allowed.
     */
    suspend fun <T> get(
        url: URL,
        headers: Map<String, String> = emptyMap(),
        read: suspend (HttpURLConnection) -> T,
    ): T {
        var address = url
        repeat(MAX_REDIRECTS + 1) {
            val connection = connect(address, headers)
            try {
                val code = connection.responseCode
                if (code !in REDIRECTS) return read(connection)
                val location = connection.getHeaderField("Location") ?: throw IOException("A redirect to nowhere")
                address = URL(address, location)
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too many redirects")
    }

    private fun connect(
        url: URL,
        headers: Map<String, String>,
    ): HttpURLConnection {
        if (!addresses.allows(url)) throw IOException("Not an address of the updater: ${url.protocol}://${url.host}")
        val connection = open(url) as? HttpURLConnection ?: throw IOException("Not an HTTP connection")
        return connection.apply {
            connectTimeout = TIMEOUT
            readTimeout = TIMEOUT
            instanceFollowRedirects = false
            useCaches = false
            setRequestProperty("User-Agent", "Pingogram")
            // An APK is compressed already, and its size and its parts have to be the file's own.
            setRequestProperty("Accept-Encoding", "identity")
            headers.forEach(::setRequestProperty)
        }
    }

    private companion object {
        val TIMEOUT = 10.seconds.inWholeMilliseconds.toInt()

        /** GitHub needs two, from the latest release to its tag and from there to the file. */
        const val MAX_REDIRECTS = 5
        val REDIRECTS = setOf(301, 302, 303, 307, 308)
    }
}
