package dev.kyralabs.pingogram.update

import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.core.data.update.UpdateInstallAnswers
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateDownloader
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateDownloads
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateInstaller
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateRepository
import dev.kyralabs.pingogram.core.testing.FakeAppUpdateDownloads
import dev.kyralabs.pingogram.core.testing.FakeAppUpdateInstaller
import dev.kyralabs.pingogram.core.testing.FakeAppUpdateRepository
import dev.kyralabs.pingogram.di.AppUpdateModule
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What Android tells the updater, up to who handles it: its answers reach the installer, a replaced app tidies up. */
@HiltAndroidTest
@UninstallModules(AppUpdateModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class)
class AppUpdateReceiverTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    private val answers = mutableListOf<Intent>()
    private val fakeDownloads = FakeAppUpdateDownloads()

    @BindValue
    @JvmField
    val updates: AppUpdateRepository = FakeAppUpdateRepository()

    @BindValue
    @JvmField
    val downloads: AppUpdateDownloads = fakeDownloads

    @BindValue
    @JvmField
    val downloader: AppUpdateDownloader = NoAppUpdates

    @BindValue
    @JvmField
    val installer: AppUpdateInstaller =
        object : AppUpdateInstaller by FakeAppUpdateInstaller(), UpdateInstallAnswers {
            override fun onStatus(answer: Intent) {
                answers += answer
            }
        }

    private val context: Application = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        hiltRule.inject()
        // The manifest of this build has no updater in it.
        val filter = IntentFilter(Intent.ACTION_MY_PACKAGE_REPLACED).apply { addAction(STATUS.action) }
        ContextCompat.registerReceiver(context, AppUpdateReceiver(), filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    @Test
    fun `hands Android's answer to the installer`() {
        broadcast(Intent(STATUS.action).putExtra("answer", 1))

        assertEquals(listOf(1), answers.map { it.getIntExtra("answer", 0) })
        assertEquals(emptyList<String>(), fakeDownloads.calls)
    }

    @Test
    fun `once the app is replaced, the downloaded file goes`() {
        broadcast(Intent(Intent.ACTION_MY_PACKAGE_REPLACED))

        awaitCall()
        assertEquals(listOf("keep null"), fakeDownloads.calls)
        assertEquals(emptyList<Intent>(), answers)
    }

    private fun broadcast(intent: Intent) {
        context.sendBroadcast(intent.setPackage(context.packageName))
        shadowOf(context.mainLooper).idle()
    }

    /** The app's scope works on another thread. */
    private fun awaitCall() {
        val end = System.nanoTime() + TIMEOUT_NANOS
        while (fakeDownloads.calls.isEmpty() && System.nanoTime() < end) Thread.sleep(POLL_MILLIS)
    }

    private companion object {
        val STATUS: Intent = AppUpdateReceiver.statusIntent(RuntimeEnvironment.getApplication())
        const val TIMEOUT_NANOS = 10_000_000_000L
        const val POLL_MILLIS = 10L
    }
}
