package dev.kyralabs.pingogram.core.notifications

import android.app.Application
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import dev.kyralabs.pingogram.core.domain.model.AppUpdateDownload
import dev.kyralabs.pingogram.core.domain.model.AppUpdateDownloadResult
import dev.kyralabs.pingogram.core.domain.model.AppUpdateStatus
import dev.kyralabs.pingogram.core.domain.model.NetworkStatus
import dev.kyralabs.pingogram.core.domain.model.StoredAppUpdate
import dev.kyralabs.pingogram.core.testing.FakeAppUpdateRepository
import dev.kyralabs.pingogram.core.testing.FakeNetworkRepository
import dev.kyralabs.pingogram.core.testing.sampleAppUpdate
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** What the Update page is told of a download, from its work and from what is on the phone. */
@RunWith(RobolectricTestRunner::class)
class WorkManagerAppUpdateDownloadsTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val update = sampleAppUpdate
    private val downloader = FakeAppUpdateDownloader(FakeAppUpdateRepository(AppUpdateStatus(update = update)))
    private val network = FakeNetworkRepository()
    private val downloads = WorkManagerAppUpdateDownloads(context, downloader, network)

    @Before
    fun setUp() {
        val executor = SynchronousExecutor()
        val configuration =
            Configuration
                .Builder()
                .setWorkerFactory(downloader)
                .setExecutor(executor)
                .setTaskExecutor(executor)
                .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, configuration)
        downloader.stored = StoredAppUpdate(bytes = 5, isReady = false)
    }

    private fun state(): AppUpdateDownload = runBlocking { downloads.download(update).first() }

    private fun work(): WorkInfo = works().single()

    private fun works(): List<WorkInfo> =
        WorkManager.getInstance(context).getWorkInfosByTag(WorkManagerAppUpdateDownloads.TAG).get()

    /** The phone gets a connection. */
    private fun connect() {
        checkNotNull(WorkManagerTestInitHelper.getTestDriver(context)).setAllConstraintsMet(work().id)
    }

    @Test
    fun `not started it tells what is there, and that a checked file is ready`() {
        assertEquals(AppUpdateDownload.NotStarted(5), state())

        downloader.stored = StoredAppUpdate(bytes = 54, isReady = true)
        assertEquals(AppUpdateDownload.Ready(54), state())
    }

    @Test
    fun `it waits while the phone is offline, and runs online`() {
        downloads.start(update)
        assertEquals(AppUpdateDownload.Running(5), state())
        network.networkStatus.value = NetworkStatus.Offline
        assertEquals(AppUpdateDownload.Waiting(5), state())

        network.networkStatus.value = FakeNetworkRepository().networkStatus.value
        downloader.onDownload = { awaitCancellation() }
        connect()
        assertEquals(WorkInfo.State.RUNNING, work().state)
        assertEquals(AppUpdateDownload.Running(5), state())
    }

    @Test
    fun `one download at a time, and the user can stop it`() {
        downloads.start(update)
        downloads.start(update)
        assertEquals(1, works().size)

        downloads.cancel(update)

        assertEquals(WorkInfo.State.CANCELLED, work().state)
        assertEquals(AppUpdateDownload.NotStarted(5), state())
    }

    @Test
    fun `it says why it failed, and starts again when asked`() {
        downloader.onDownload = { AppUpdateDownloadResult.NoRoom }
        downloads.start(update)
        connect()
        assertEquals(AppUpdateDownload.Failed(AppUpdateDownloadResult.NoRoom, 5), state())

        downloads.start(update)
        assertEquals(AppUpdateDownload.Running(5), state())
    }

    @Test
    fun `another version stops it and takes its place`() {
        downloads.start(update)

        runBlocking { downloads.keepOnly(update) }
        assertEquals(WorkInfo.State.ENQUEUED, work().state)

        val newer = update.copy(versionName = "2.10.1", versionCode = 2_100_100)
        runBlocking { downloads.keepOnly(newer) }
        assertEquals(WorkInfo.State.CANCELLED, work().state)
        assertEquals(listOf(update, newer), downloader.kept)
    }
}
