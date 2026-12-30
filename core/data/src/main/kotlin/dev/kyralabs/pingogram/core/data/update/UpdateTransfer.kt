package dev.kyralabs.pingogram.core.data.update

import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection

/** One connection of an update's download, from [addresses] into its part in [files]. Blocks, so only on `io`. */
internal class UpdateTransfer(
    private val addresses: UpdateAddresses,
    private val http: UpdateHttp,
    private val files: UpdateFiles,
) {
    /**
     * Downloads what is missing of [update]'s part: only the rest, if GitHub still has the file the part is of, else
     * the whole file from its start. GitHub's file servers ignore `If-Range` and send the rest of whatever file they
     * have today, so the tag of the answer itself has to be the part's.
     *
     * @throws IOException when the connection is lost, or GitHub answers with anything but the file, such as the rest
     *   of another one; the next try then starts over.
     */
    suspend fun resume(
        update: AppUpdate,
        onProgress: suspend (bytes: Long) -> Unit,
    ) {
        val part = files.part(update)
        // Without a tag nothing tells whether the part and the file on GitHub belong together.
        val tag =
            files
                .tag(update)
                .takeIf(File::exists)
                ?.readText()
                .orEmpty()
        val start = if (tag.isEmpty()) 0 else part.length()
        val headers = if (start > 0) mapOf("Range" to "bytes=$start-", "If-Range" to tag) else emptyMap()
        http.get(addresses.apk(update), headers) { connection ->
            val isRest = start > 0 && connection.sendsFrom(start, update.file.size, tag)
            if (!isRest && connection.responseCode != HttpURLConnection.HTTP_OK) {
                // Such as 416, when the part is longer than the file, or a file with another tag.
                if (start > 0) files.tag(update).delete()
                throw IOException("GitHub answered ${connection.responseCode}")
            }
            FileOutputStream(part, isRest).use { output ->
                // Only once the old part is emptied: it must never carry the new file's tag.
                if (!isRest) files.tag(update).writeText(connection.getHeaderField("ETag").orEmpty())
                connection.inputStream.copyTo(output, if (isRest) start else 0, update.file.size, onProgress)
            }
        }
    }

    /** Whether the answer is the rest from byte [start] on, of the file of [size] bytes that has this [tag]. */
    private fun HttpURLConnection.sendsFrom(
        start: Long,
        size: Long,
        tag: String,
    ): Boolean =
        responseCode == HttpURLConnection.HTTP_PARTIAL &&
            getHeaderField("ETag") == tag &&
            getHeaderField("Content-Range") == "bytes $start-${size - 1}/$size"

    private suspend fun InputStream.copyTo(
        output: FileOutputStream,
        start: Long,
        size: Long,
        onProgress: suspend (bytes: Long) -> Unit,
    ) {
        val buffer = ByteArray(BUFFER)
        var bytes = start
        while (bytes < size) {
            currentCoroutineContext().ensureActive()
            // Never more than the release names, however much is sent.
            val count = read(buffer, 0, minOf(BUFFER.toLong(), size - bytes).toInt())
            if (count < 0) throw IOException("The file ended early")
            output.write(buffer, 0, count)
            bytes += count
            onProgress(bytes)
        }
    }

    private companion object {
        const val BUFFER = 64 * 1024
    }
}
