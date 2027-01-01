package dev.kyralabs.pingogram.core.demo

import dev.kyralabs.pingogram.core.tdlib.TdResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * A demo file counts as downloaded only once it is whole: two screens ask for the same file at once (the sticker
 * panel's tab and grid), on real threads here, as the IO dispatcher's are.
 */
class DemoFileWriteTest {
    @TempDir
    lateinit var dir: File

    /** Whatever waits on a write is this scope's, not the test's own, which would wait for it to end. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val writes = AtomicInteger()

    /** The writer has written the first half and waits for [finish]. */
    private val halfWritten = CountDownLatch(1)
    private val finish = CountDownLatch(1)

    private fun client(writer: DemoFileWriter): DemoTdlibClient =
        DemoTdlibClient(
            text = { "Text $it" },
            journal =
                DemoJournal(
                    object : DemoJournalStorage {
                        override fun read() = emptyList<String>()

                        override fun append(line: String) = Unit
                    },
                ),
            directory = dir,
            fileWriter = writer,
            scope = scope,
            io = Dispatchers.IO,
            clock = { NOW },
        )

    /** Writes the first half, then the rest once the test lets it [finish], as a picture's rows are compressed. */
    private val inTwoHalves =
        DemoFileWriter { _, target ->
            writes.incrementAndGet()
            target.writeText(HALF)
            halfWritten.countDown()
            finish.await()
            target.appendText(REST)
        }

    private suspend fun awaitHalfWritten() =
        withContext(Dispatchers.IO) { check(halfWritten.await(WRITE_WAIT_SECONDS, TimeUnit.SECONDS)) { "not written" } }

    /** Lets a waiting write go on and waits until it has ended, as JUnit deletes [dir] next. */
    @AfterEach
    fun stop() {
        finish.countDown()
        runBlocking { withTimeout(WRITE_WAIT_SECONDS.seconds) { scope.coroutineContext.job.cancelAndJoin() } }
    }

    private suspend fun DemoTdlibClient.ask(function: TdApi.Function<TdApi.File>): TdApi.File =
        (send(function) as TdResult.Success).value

    private fun download() = TdApi.DownloadFile(DemoFile.Sticker.id, 32, 0, 0, false)

    @Test
    fun `a file asked for again while it is being written is not downloaded before it is whole`() =
        runBlocking {
            withTimeout(30.seconds) {
                val client = client(inTwoHalves)

                val first = scope.async { client.ask(download()) }
                awaitHalfWritten()
                val looked = client.ask(TdApi.GetFile(DemoFile.Sticker.id))
                val second = scope.async { client.ask(download()) }
                val answeredEarly = withTimeoutOrNull(EARLY) { second.await() }
                finish.countDown()
                val answers = listOf(first.await(), second.await())

                assertFalse(looked.local.isDownloadingCompleted, "looked up while it was half written")
                assertNull(answeredEarly?.local?.path, "downloaded again while it was half written")
                assertTrue(answers.all { it.local.isDownloadingCompleted })
                assertEquals(listOf(HALF + REST, HALF + REST), answers.map { File(it.local.path).readText() })
                assertEquals(1, writes.get())
            }
        }

    @Test
    fun `a file a process left half written is not downloaded, and is written whole when asked for`() =
        runBlocking {
            withTimeout(30.seconds) {
                // The process ends while this write waits: it never finishes.
                scope.launch { client(inTwoHalves).ask(download()) }
                awaitHalfWritten()
                val restarted = client { _, target -> target.writeText(HALF + REST) }

                val looked = restarted.ask(TdApi.GetFile(DemoFile.Sticker.id))
                val downloaded = restarted.ask(download())
                val kept = checkNotNull(dir.listFiles()).filter { it.isFile }.map { it.name }

                assertFalse(looked.local.isDownloadingCompleted, "what the ended process left counts as the file")
                assertTrue(downloaded.local.isDownloadingCompleted)
                assertEquals(HALF + REST, File(downloaded.local.path).readText())
                assertEquals(listOf(DemoFile.Sticker.fileName), kept)
            }
        }

    @Test
    fun `a file whose writing fails half way is not downloaded`() =
        runBlocking {
            withTimeout(30.seconds) {
                val client =
                    client { _, target ->
                        target.writeText(HALF)
                        error("the disk is full")
                    }

                val downloaded = client.ask(download())
                val looked = client.ask(TdApi.GetFile(DemoFile.Sticker.id))

                assertFalse(downloaded.local.isDownloadingCompleted)
                assertFalse(looked.local.isDownloadingCompleted)
                assertFalse(dir.resolve(DemoFile.Sticker.fileName).exists())
            }
        }

    private companion object {
        const val NOW = 1_700_000_000
        const val HALF = "half"
        const val REST = " and the rest"
        const val WRITE_WAIT_SECONDS = 20L

        /** How long the second download is watched for an answer it must not give yet. */
        val EARLY = 300.milliseconds
    }
}
