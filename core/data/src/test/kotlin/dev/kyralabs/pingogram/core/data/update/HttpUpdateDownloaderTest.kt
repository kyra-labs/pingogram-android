package dev.kyralabs.pingogram.core.data.update

import dev.kyralabs.pingogram.core.domain.model.AppUpdateDownloadResult
import dev.kyralabs.pingogram.core.domain.model.NetworkStatus
import dev.kyralabs.pingogram.core.domain.model.StoredAppUpdate
import dev.kyralabs.pingogram.core.testing.FakeNetworkRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** A whole download: its tries, its checks, and what is left on the phone after each way it can end. */
@OptIn(ExperimentalCoroutinesApi::class)
class HttpUpdateDownloaderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val apk = ByteArray(200_000) { (it * 31).toByte() }
    private val update = appUpdate(apk)
    private val github = FakeHttp { body = apk }
    private val network = FakeNetworkRepository()
    private val files by lazy { UpdateFiles(File(folder.root, "update")) }
    private var isGenuine = true
    private var freeSpace = Long.MAX_VALUE

    private fun TestScope.downloader(): HttpUpdateDownloader {
        val addresses = UpdateAddresses()
        val transfer = UpdateTransfer(addresses, UpdateHttp(addresses, github::open), files)
        val io = StandardTestDispatcher(testScheduler)
        return HttpUpdateDownloader(transfer, files, { _, _ -> isGenuine }, network, io) { freeSpace }
    }

    private fun left(): Set<String> =
        files.folder
            .list()
            .orEmpty()
            .toSet()

    @Test
    fun `a whole and genuine file is ready, and asked for only once`() =
        runTest {
            assertEquals(AppUpdateDownloadResult.Ready, downloader().download(update) {})
            assertEquals(AppUpdateDownloadResult.Ready, downloader().download(update) {})

            assertArrayEquals(apk, files.checked(update).readBytes())
            assertEquals(StoredAppUpdate(bytes = 200_000, isReady = true), downloader().stored(update))
            assertEquals(setOf(update.file.name), left())
            assertEquals(1, github.requests.size)
        }

    @Test
    fun `a file that is not Pingogram's is deleted`() =
        runTest {
            isGenuine = false

            assertEquals(AppUpdateDownloadResult.NotGenuine, downloader().download(update) {})
            assertEquals(emptySet<String>(), left())
        }

    @Test
    fun `only one version is kept`() =
        runTest {
            downloader().download(update) {}
            val newer = appUpdate(apk, versionName = "2.10.1", versionCode = 2_100_100)

            downloader().download(newer) {}

            assertEquals(setOf(newer.file.name), left())
            assertEquals(StoredAppUpdate(bytes = 0, isReady = false), downloader().stored(update))
            downloader().keepOnly(null)
            assertEquals(emptySet<String>(), left())
        }

    @Test
    fun `it needs room for the rest of the file and the file once more`() =
        runTest {
            freeSpace = 399_999
            assertEquals(AppUpdateDownloadResult.NoRoom, downloader().download(update) {})
            assertEquals(0, github.requests.size)

            files.part(update).writeBytes(ByteArray(1))
            assertEquals(AppUpdateDownloadResult.Ready, downloader().download(update) {})
        }

    @Test
    fun `a lost connection is tried again, and what arrives starts the count anew`() =
        runTest {
            var tries = 0
            github.answer = {
                tries++
                body = apk
                answerHeaders["ETag"] = "\"one\""
                if (tries % 4 != 0) failure = IOException("lost") else breaksAfter = 50_000
            }

            // Three tries fail, the fourth brings a part; then three more may fail.
            assertEquals(AppUpdateDownloadResult.NoConnection, downloader().download(update) {})
            assertTrue(tries > 4)
            assertTrue(currentTime >= 17_000)
            assertTrue(files.part(update).length() > 0)
        }

    @Test
    fun `offline and full phones are told at once, and keep what is there`() =
        runTest {
            github.answer = {
                body = apk
                answerHeaders["ETag"] = "\"one\""
                breaksAfter = 50_000
                network.networkStatus.value = NetworkStatus.Offline
            }
            assertEquals(AppUpdateDownloadResult.Offline, downloader().download(update) {})
            assertEquals(StoredAppUpdate(bytes = 50_000, isReady = false), downloader().stored(update))

            network.networkStatus.value = FakeNetworkRepository().networkStatus.value
            github.answer = {
                failure = IOException("no space left on device")
                freeSpace = 0
            }
            assertEquals(AppUpdateDownloadResult.NoRoom, downloader().download(update) {})
            assertEquals(50_000, files.part(update).length())
            assertEquals(0, currentTime)
        }

    @Test
    fun `cancelled it keeps the part, and the next download waits for it to stop`() =
        runTest {
            val downloader = downloader()
            github.answer = { failure = IOException("lost") }
            val first = launch { downloader.download(update) {} }
            testScheduler.runCurrent()
            val second = async { downloader.download(update) {} }
            testScheduler.runCurrent()
            assertEquals(1, github.requests.size)

            github.answer = { body = apk }
            first.cancelAndJoin()

            assertEquals(AppUpdateDownloadResult.Ready, second.await())
            assertFalse(files.part(update).exists())
        }
}
