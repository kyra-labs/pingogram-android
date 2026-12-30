package dev.kyralabs.pingogram.core.data.update

import android.app.Application
import android.content.Intent
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.datastore.DataStoreAppUpdateStore
import dev.kyralabs.pingogram.core.domain.model.AppInfo
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateRepository
import dev.kyralabs.pingogram.core.testing.FakeDemoRepository
import dev.kyralabs.pingogram.core.testing.FakeNetworkRepository
import dev.kyralabs.pingogram.core.testing.FakeProxyRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** The updater's parts as `:app` gets them, made by hand. */
@RunWith(RobolectricTestRunner::class)
class AppUpdaterTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context: Application = RuntimeEnvironment.getApplication()

    /** Watching it costs time, so nothing may ask for it while the app starts. */
    private var asksForNetwork = false

    private fun updater(installer: String?) =
        AppUpdater(
            context,
            AppInfo("2.9.1", versionCode = 2_090_100, flavor = "foss", installer = installer),
            network = { FakeNetworkRepository().also { asksForNetwork = true } },
            io = Dispatchers.Unconfined,
            feed = "",
        )

    private val clock =
        object : WallClock {
            override fun now(): Instant = Instant.EPOCH

            override fun zone(): ZoneId = ZoneOffset.UTC

            override val minutes: SharedFlow<Instant> = MutableSharedFlow()
        }

    private val file by lazy { File(folder.root, "settings.preferences_pb") }

    private fun TestScope.repository(installer: String?): AppUpdateRepository =
        updater(installer).repository(
            store = DataStoreAppUpdateStore(PreferenceDataStoreFactory.create(scope = backgroundScope) { file }),
            clock = clock,
            demo = FakeDemoRepository(),
            proxies = { FakeProxyRepository() },
            keepOnly = {},
        )

    @Test
    fun `updates an app installed by hand`() = runTest { assertTrue(repository(installer = null).isActive.first()) }

    @Test
    fun `asks for the network only once a check is due`() =
        runTest {
            val updates = repository(installer = null)
            updates.isActive.first()
            updates.status.first()
            assertFalse(asksForNetwork)

            updates.checkIfDue()

            assertTrue(asksForNetwork)
        }

    @Test
    fun `leaves an app from a store alone`() =
        runTest { assertFalse(repository(installer = "com.android.vending").isActive.first()) }

    @Test
    fun `its installer takes Android's answers`() =
        runTest {
            val installer = updater(installer = null).installer(Intent("status"), this, flowOf(false)) { true }

            assertTrue(installer is UpdateInstallAnswers)
        }
}
