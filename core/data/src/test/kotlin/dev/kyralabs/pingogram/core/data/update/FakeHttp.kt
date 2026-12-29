package dev.kyralabs.pingogram.core.data.update

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Answers the updater's requests as [answer] sets each connection up, and keeps them; nothing goes on the network. */
internal class FakeHttp(
    var answer: FakeConnection.() -> Unit = {},
) {
    val requests = mutableListOf<FakeConnection>()

    fun open(url: URL): HttpURLConnection = FakeConnection(url).also { requests += it.apply(answer) }

    /** Redirects each address of [hops] to the next one, and answers the last with [last]. */
    fun redirects(
        vararg hops: String,
        last: FakeConnection.() -> Unit = {},
    ) {
        answer = {
            val next = hops.indexOf(url.toString()) + 1
            if (next in hops.indices) {
                code = 302
                answerHeaders["Location"] = hops[next]
            } else {
                last()
            }
        }
    }
}

internal class FakeConnection(
    url: URL,
) : HttpURLConnection(url) {
    val sentHeaders = mutableMapOf<String, String>()
    val answerHeaders = mutableMapOf<String, String>()
    var code = 200
    var body = ByteArray(0)

    /** Thrown instead of an answer. */
    var failure: IOException? = null

    /** Thrown once this many bytes of [body] were read. */
    var breaksAfter: Int? = null
    var disconnected = false

    /** Sets the answer up once the request's headers are there. */
    var onAnswer: () -> Unit = {}

    override fun setRequestProperty(
        key: String,
        value: String,
    ) {
        sentHeaders[key] = value
    }

    override fun getResponseCode(): Int {
        failure?.let { throw it }
        onAnswer()
        onAnswer = {}
        return code
    }

    override fun getHeaderField(name: String): String? = answerHeaders[name]

    override fun getInputStream(): InputStream {
        val breakAt = breaksAfter ?: return ByteArrayInputStream(body)
        return object : ByteArrayInputStream(body, 0, breakAt) {
            override fun read(
                target: ByteArray,
                offset: Int,
                length: Int,
            ): Int = super.read(target, offset, length).also { if (it < 0) throw IOException("Connection lost") }
        }
    }

    override fun connect() = Unit

    override fun usingProxy(): Boolean = false

    override fun disconnect() {
        disconnected = true
    }
}
