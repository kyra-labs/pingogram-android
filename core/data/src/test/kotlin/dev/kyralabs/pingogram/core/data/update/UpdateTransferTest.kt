package dev.kyralabs.pingogram.core.data.update

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

/** One connection of a download: the whole file, the rest of one, and answers that are neither. */
class UpdateTransferTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val apk = ByteArray(200_000) { (it * 31).toByte() }
    private val update = appUpdate(apk)
    private val github = FakeHttp { sendFile() }
    private lateinit var files: UpdateFiles
    private lateinit var transfer: UpdateTransfer

    @Before
    fun setUp() {
        files = UpdateFiles(folder.root)
        val addresses = UpdateAddresses()
        transfer = UpdateTransfer(addresses, UpdateHttp(addresses, github::open), files)
    }

    /** Answers as GitHub's file servers do: the asked range, whatever `If-Range` says, with today's file's tag. */
    private fun FakeConnection.sendFile(tag: String? = "\"one\"") {
        onAnswer = {
            val start = sentHeaders["Range"]?.removeSurrounding("bytes=", "-")?.toInt()
            if (tag != null) answerHeaders["ETag"] = tag
            if (start != null) {
                code = 206
                body = apk.copyOfRange(start, apk.size)
                answerHeaders["Content-Range"] = "bytes $start-${apk.size - 1}/${apk.size}"
            } else {
                code = 200
                body = apk
            }
        }
    }

    private suspend fun fails(): Boolean = runCatching { transfer.resume(update) {} }.exceptionOrNull() is IOException

    @Test
    fun `downloads the file from the release's own address, and says how far it is`() =
        runTest {
            val progress = mutableListOf<Long>()

            transfer.resume(update) { progress += it }

            val request = github.requests.single()
            assertEquals(
                "https://github.com/kyra-labs/pingogram-android/releases/download/v2.10.0/${update.file.name}",
                request.url.toString(),
            )
            assertFalse("Range" in request.sentHeaders)
            assertArrayEquals(apk, files.part(update).readBytes())
            assertEquals(progress.sorted(), progress)
            assertEquals(apk.size.toLong(), progress.last())
            // Not the file that may be installed: nothing has checked it.
            assertFalse(files.checked(update).exists())
        }

    @Test
    fun `goes on where the connection was lost`() =
        runTest {
            github.answer = {
                sendFile()
                breaksAfter = 150_000
            }
            assertTrue(fails())
            assertEquals(150_000, files.part(update).length())

            github.answer = { sendFile() }
            val progress = mutableListOf<Long>()
            transfer.resume(update) { progress += it }

            assertEquals("bytes=150000-", github.requests.last().sentHeaders["Range"])
            assertEquals("\"one\"", github.requests.last().sentHeaders["If-Range"])
            assertTrue(progress.first() > 150_000)
            assertArrayEquals(apk, files.part(update).readBytes())
        }

    @Test
    fun `the rest of another file of the same size is not taken, and the next one starts over`() =
        runTest {
            for (tag in listOf("\"another file\"", null)) {
                files.part(update).writeBytes(ByteArray(150_000))
                files.tag(update).writeText("\"one\"")
                github.answer = { sendFile(tag) }

                assertTrue(fails())

                assertEquals("bytes=150000-", github.requests.last().sentHeaders["Range"])
                assertEquals(150_000, files.part(update).length())
                github.answer = { sendFile("\"another file\"") }
                transfer.resume(update) {}
                assertFalse("Range" in github.requests.last().sentHeaders)
                assertArrayEquals(apk, files.part(update).readBytes())
                assertEquals("\"another file\"", files.tag(update).readText())
            }
        }

    @Test
    fun `starts over when GitHub sends the whole file again`() =
        runTest {
            files.part(update).writeBytes(ByteArray(150_000))
            files.tag(update).writeText("\"another file\"")
            github.answer = {
                body = apk
                answerHeaders["ETag"] = "\"one\""
            }

            transfer.resume(update) {}

            assertEquals("bytes=150000-", github.requests.single().sentHeaders["Range"])
            assertArrayEquals(apk, files.part(update).readBytes())
            assertEquals("\"one\"", files.tag(update).readText())
        }

    @Test
    fun `starts over without a tag to tell the file by`() =
        runTest {
            files.part(update).writeBytes(ByteArray(150_000))

            transfer.resume(update) {}

            assertFalse("Range" in github.requests.single().sentHeaders)
            assertArrayEquals(apk, files.part(update).readBytes())
        }

    @Test
    fun `an answer that is not the rest it asked for is thrown away, and the next one starts over`() =
        runTest {
            val wrong: List<FakeConnection.() -> Unit> =
                listOf(
                    { code = 416 },
                    {
                        code = 206
                        answerHeaders["ETag"] = "\"one\""
                        answerHeaders["Content-Range"] = "bytes 0-199999/200000"
                    },
                    {
                        code = 206
                        answerHeaders["ETag"] = "\"one\""
                        answerHeaders["Content-Range"] = "bytes 150000-299999/300000"
                    },
                )

            wrong.forEach { answer ->
                files.part(update).writeBytes(apk.copyOf(150_000))
                files.tag(update).writeText("\"one\"")
                github.answer = answer
                assertTrue(fails())
                assertEquals(150_000, files.part(update).length())

                github.answer = { sendFile() }
                transfer.resume(update) {}
                assertFalse("Range" in github.requests.last().sentHeaders)
                assertArrayEquals(apk, files.part(update).readBytes())
            }
        }

    @Test
    fun `an error keeps what is there, and more bytes than the release names are not taken`() =
        runTest {
            files.part(update).writeBytes(apk.copyOf(150_000))
            files.tag(update).writeText("\"one\"")
            github.answer = { failure = IOException("offline") }
            assertTrue(fails())
            assertEquals(150_000, files.part(update).length())

            files.keepOnly(null)
            github.answer = { body = apk + ByteArray(1_000_000) }
            transfer.resume(update) {}
            assertEquals(apk.size.toLong(), files.part(update).length())
        }
}
