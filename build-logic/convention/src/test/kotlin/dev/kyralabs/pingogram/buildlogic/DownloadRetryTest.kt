package dev.kyralabs.pingogram.buildlogic

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.ProtocolException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.security.cert.CertificateException
import java.time.Duration
import javax.net.ssl.SSLHandshakeException

class DownloadRetryTest {
    private val waits = mutableListOf<Duration>()
    private val log = mutableListOf<String>()
    private var attempts = 0

    /** A download whose first attempts fail with [failures], one each. */
    private fun download(vararg failures: IOException) =
        retryTransientFailures(log::add, waits::add) { failures.getOrNull(attempts++)?.let { throw it } }

    @Test
    fun `a download that works is not repeated`() {
        download()

        assertTrue(attempts == 1 && waits.isEmpty() && log.isEmpty())
    }

    @Test
    fun `each failure that can pass by itself waits longer than the one before`() {
        download(HttpStatusException(503, "Service Unavailable"), ConnectException("refused"), EOFException())

        assertEquals(4, attempts)
        assertEquals(listOf(5L, 15L, 40L), waits.map(Duration::toSeconds))
    }

    @Test
    fun `the log says what failed and how long the build waits`() {
        download(HttpStatusException(503, "Service Unavailable"))

        assertEquals(
            listOf("The download failed (HTTP 503 Service Unavailable). Trying again in 5 seconds."),
            log,
        )
    }

    @Test
    fun `after the last attempt its failure is thrown, without another wait`() {
        val last = HttpStatusException(502, "Bad Gateway")
        val before = List(DOWNLOAD_RETRY_WAITS.size) { HttpStatusException(503, null) }

        val thrown = assertThrows<IOException> { download(*before.toTypedArray(), last) }

        assertSame(last, thrown)
        assertTrue(attempts == 4 && waits == DOWNLOAD_RETRY_WAITS)
    }

    @Test
    fun `a failure that stays is thrown at once, also after one that could pass`() {
        val missing = HttpStatusException(404, "Not Found")

        val thrown = assertThrows<IOException> { download(HttpStatusException(500, null), missing) }

        assertSame(missing, thrown)
        assertEquals(2, attempts)
    }

    @ParameterizedTest
    @ValueSource(ints = [429, 500, 502, 503, 504, 599])
    fun `an overloaded or broken server can recover`(status: Int) {
        assertTrue(HttpStatusException(status, null).isTransient)
    }

    @ParameterizedTest
    @ValueSource(ints = [301, 400, 401, 403, 404, 410, 416, 600])
    fun `any other answer stays`(status: Int) {
        assertTrue(!HttpStatusException(status, null).isTransient)
    }

    @ParameterizedTest
    @MethodSource("brokenConnections")
    fun `a timeout or a broken connection can pass`(failure: IOException) {
        assertTrue(failure.isTransient)
    }

    @ParameterizedTest
    @MethodSource("lastingFailures")
    fun `a certificate, a redirect loop or a full disk does not pass`(failure: IOException) {
        assertTrue(!failure.isTransient)
    }

    @Test
    fun `an answer other than the file is reported with its status`(
        @TempDir dir: File,
    ) {
        val failure = assertThrows<HttpStatusException> { fetch(FakeConnection(503, "down"), dir.resolve("a.aar")) }

        assertEquals("HTTP 503 Service Unavailable", failure.message)
    }

    @Test
    fun `a file that arrives whole is kept`(
        @TempDir dir: File,
    ) {
        val file = dir.resolve("a.aar")

        fetch(FakeConnection(200, "an AAR"), file)

        assertEquals("an AAR", file.readText())
    }

    @Test
    fun `a file of unknown size is kept`(
        @TempDir dir: File,
    ) {
        val file = dir.resolve("a.aar")

        fetch(FakeConnection(200, "an AAR", announced = -1), file)

        assertEquals("an AAR", file.readText())
    }

    @Test
    fun `a connection that closes halfway counts as broken`(
        @TempDir dir: File,
    ) {
        val connection = FakeConnection(200, "an A", announced = 6)

        val failure = assertThrows<IOException> { fetch(connection, dir.resolve("a.aar")) }

        assertTrue(failure.isTransient && "4 of 6 bytes" in failure.summary, failure.summary)
    }

    private fun fetch(
        connection: FakeConnection,
        file: File,
    ) = PrebuiltAar.httpDownload(FakeConnection.ADDRESS, file) { connection }

    /** Answers with [status] and [body], of [announced] bytes by its header, without a network. */
    private class FakeConnection(
        private val status: Int,
        private val body: String,
        private val announced: Long = body.length.toLong(),
    ) : HttpURLConnection(ADDRESS.toURL()) {
        override fun getResponseCode() = status

        override fun getResponseMessage() = if (status == HTTP_UNAVAILABLE) "Service Unavailable" else "OK"

        override fun getInputStream() = body.byteInputStream()

        override fun getContentLengthLong() = announced

        override fun connect() = Unit

        override fun disconnect() = Unit

        override fun usingProxy() = false

        companion object {
            val ADDRESS = URI("https://example.invalid/a.aar")
        }
    }

    private companion object {
        @JvmStatic
        fun brokenConnections() =
            listOf(
                SocketTimeoutException("Read timed out"),
                ConnectException("Connection refused"),
                NoRouteToHostException("No route to host"),
                SocketException("Connection reset"),
                UnknownHostException("github.com"),
                EOFException("the connection closed"),
                SSLHandshakeException("Remote host terminated the handshake").apply { initCause(EOFException()) },
            )

        @JvmStatic
        fun lastingFailures() =
            listOf(
                SSLHandshakeException("not trusted").apply { initCause(CertificateException("unknown issuer")) },
                ProtocolException("Server redirected too many times"),
                IOException("No space left on device"),
            )
    }
}
