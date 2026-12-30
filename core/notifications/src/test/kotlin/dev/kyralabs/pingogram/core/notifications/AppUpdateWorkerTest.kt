package dev.kyralabs.pingogram.core.notifications

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.work.ListenableWorker.Result
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import dev.kyralabs.pingogram.core.domain.model.AppUpdateDownloadResult
import dev.kyralabs.pingogram.core.domain.model.AppUpdateStatus
import dev.kyralabs.pingogram.core.testing.FakeAppUpdateRepository
import dev.kyralabs.pingogram.core.testing.sampleAppUpdate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** [AppUpdateWorker] with a fake download: what it downloads, how it ends, and what its notifications say. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class AppUpdateWorkerTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val update = sampleAppUpdate
    private val updates = FakeAppUpdateRepository(AppUpdateStatus(update = update))

    @Before
    fun setUp() {
        context.registerLauncherActivity()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        // The notification's "Cancel" is WorkManager's own pending intent.
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    private fun worker(
        downloader: FakeAppUpdateDownloader,
        versionCode: Long = update.versionCode,
    ): AppUpdateWorker {
        val input =
            workDataOf(
                AppUpdateWorker.VERSION_CODE to versionCode,
                AppUpdateWorker.VERSION_NAME to update.versionName,
                AppUpdateWorker.SIZE to update.file.size,
            )
        return TestListenableWorkerBuilder<AppUpdateWorker>(context, input).setWorkerFactory(downloader).build()
    }

    private fun TestScope.downloader() = FakeAppUpdateDownloader(updates, testScheduler.timeSource)

    private fun title(notification: Notification?) = notification?.let { shadowOf(it).contentTitle?.toString() }

    private fun finished(): String? =
        title(
            shadowOf(manager).getNotification(
                AppUpdateNotificationBuilder.FINISHED_TAG,
                AppUpdateNotificationBuilder.NOTIFICATION_ID,
            ),
        )

    private fun running(): Notification? =
        shadowOf(manager).getNotification(AppUpdateNotificationBuilder.NOTIFICATION_ID)

    @Test
    fun `downloads the version it was started for, and says when it can be installed`() =
        runTest {
            val downloader = downloader()

            assertEquals(Result.success(), worker(downloader).doWork())

            assertEquals(listOf(update), downloader.downloaded)
            assertEquals("Pingogram 2.10.0 is ready to install", finished())
        }

    @Test
    fun `does nothing once a check has found another version`() =
        runTest {
            val downloader = downloader()

            assertEquals(Result.failure(), worker(downloader, versionCode = 2_090_900).doWork())

            assertEquals(emptyList<Any>(), downloader.downloaded)
            assertNull(finished())
        }

    @Test
    fun `offline it waits without a word, any other end says so`() =
        runTest {
            val downloader = downloader()
            downloader.onDownload = { AppUpdateDownloadResult.Offline }
            assertEquals(Result.retry(), worker(downloader).doWork())
            assertNull(finished())

            listOf(
                AppUpdateDownloadResult.NoConnection,
                AppUpdateDownloadResult.NoRoom,
                AppUpdateDownloadResult.NotGenuine,
            ).forEach { reason ->
                downloader.onDownload = { reason }

                val result = worker(downloader).doWork()

                assertEquals(Result.failure(workDataOf(AppUpdateWorker.REASON to reason.name)), result)
                assertEquals("Couldn't download Pingogram 2.10.0", finished())
            }
        }

    @Test
    fun `how the last download ended is gone while the next one runs`() =
        runTest {
            val downloader = downloader()
            downloader.onDownload = { AppUpdateDownloadResult.NoRoom }
            worker(downloader).doWork()
            assertEquals("Couldn't download Pingogram 2.10.0", finished())

            downloader.onDownload = {
                assertNull(finished())
                AppUpdateDownloadResult.Ready
            }
            worker(downloader).doWork()

            assertEquals("Pingogram 2.10.0 is ready to install", finished())
        }

    @Test
    fun `shows how far it is at most once a second, and the end at once`() =
        runTest {
            val downloader = downloader()
            val shown = mutableListOf<String?>()
            downloader.onDownload = { onProgress ->
                for (megabytes in listOf(10L, 11L, 12L, 13L, 14L)) {
                    onProgress(megabytes * 1_000_000)
                    shown += running()?.let { shadowOf(it).contentText?.toString() }
                    delay(400)
                }
                onProgress(update.file.size)
                shown += running()?.let { shadowOf(it).contentText?.toString() }
                AppUpdateDownloadResult.Ready
            }

            worker(downloader).doWork()

            val first = "10 MB of 54 MB"
            val second = "13 MB of 54 MB"
            assertEquals(listOf(first, first, first, second, second, "54 MB of 54 MB"), shown)
            assertEquals("Downloading Pingogram 2.10.0", title(running()))
            assertEquals(
                "Cancel",
                running()
                    ?.actions
                    ?.single()
                    ?.title
                    ?.toString(),
            )
        }
}
