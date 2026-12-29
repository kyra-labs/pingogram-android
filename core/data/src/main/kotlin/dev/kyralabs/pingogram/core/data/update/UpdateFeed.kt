package dev.kyralabs.pingogram.core.data.update

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection

/** What asking for the newest release's `update.json` came to. */
internal sealed interface UpdateFeedAnswer {
    data class Release(
        val manifest: UpdateManifest,
    ) : UpdateFeedAnswer

    /** GitHub could not be reached. */
    data object NoConnection : UpdateFeedAnswer

    /** GitHub answered with something else: an error, a file too large, or one the app cannot read or believe. */
    data object Unusable : UpdateFeedAnswer
}

/** Reads the newest release's `update.json` ([UpdateManifestParser]) from [addresses], at most 256 KB of it. */
internal class UpdateFeed(
    private val addresses: UpdateAddresses,
    private val http: UpdateHttp,
    private val io: CoroutineDispatcher,
) {
    suspend fun newestRelease(): UpdateFeedAnswer =
        withContext(io) {
            try {
                http.get(addresses.manifest) { connection ->
                    if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                        UpdateFeedAnswer.Unusable
                    } else {
                        connection.inputStream.use { it.readManifest() }
                    }
                }
            } catch (_: IOException) {
                UpdateFeedAnswer.NoConnection
            }
        }

    private fun InputStream.readManifest(): UpdateFeedAnswer {
        // One byte more than allowed tells a file that is too large from one that just fits.
        val bytes = readUpTo(MAX_BYTES + 1)
        val manifest = if (bytes.size > MAX_BYTES) null else UpdateManifestParser.parse(bytes.toString(Charsets.UTF_8))
        return if (manifest == null) UpdateFeedAnswer.Unusable else UpdateFeedAnswer.Release(manifest)
    }

    internal companion object {
        const val MAX_BYTES = 256 * 1024
    }
}

/** At most [limit] bytes of the stream: `readNBytes` is Android 13+ only. */
private fun InputStream.readUpTo(limit: Int): ByteArray {
    val buffer = ByteArray(limit)
    var read = 0
    while (read < limit) {
        val count = read(buffer, read, limit - read)
        if (count < 0) break
        read += count
    }
    return buffer.copyOf(read)
}
