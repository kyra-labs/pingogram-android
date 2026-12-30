package dev.kyralabs.pingogram.core.data.update

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.datastore.DataStoreAppUpdateStore
import dev.kyralabs.pingogram.core.domain.model.AppInfo
import dev.kyralabs.pingogram.core.domain.model.AppUpdateCheck
import dev.kyralabs.pingogram.core.domain.model.AppUpdateStatus
import dev.kyralabs.pingogram.core.domain.model.NetworkStatus
import dev.kyralabs.pingogram.core.domain.model.Proxy
import dev.kyralabs.pingogram.core.domain.model.ProxyType
import dev.kyralabs.pingogram.core.domain.model.SavedProxy
import dev.kyralabs.pingogram.core.testing.FakeDemoRepository
import dev.kyralabs.pingogram.core.testing.FakeNetworkRepository
import dev.kyralabs.pingogram.core.testing.FakeProxyRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** When the updater asks GitHub, what it remembers of the answer, and what the chat list and the page are told. */
@RunWith(RobolectricTestRunner::class)
class GitHubAppUpdateRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val github = FakeHttp { body = updateJson().toByteArray() }
    private val demo = FakeDemoRepository()
    private val network = FakeNetworkRepository()
    private val online = network.networkStatus.value
    private val proxy = Proxy("example.org", 443, ProxyType.Mtproto("00"))
    private val behindProxy =
        FakeProxyRepository(listOf(SavedProxy(1, proxy, isEnabled = true, lastUsedDate = 0, name = "")))
    private var proxies = FakeProxyRepository()
    private var now = Instant.parse("2027-01-05T09:41:00Z")

    /** The versions whose downloads were told to stay. */
    private val kept = mutableListOf<String?>()

    private fun TestScope.repository(
        installed: Long = 2_090_100,
        installer: String? = null,
    ): GitHubAppUpdateRepository {
        val addresses = UpdateAddresses()
        val io = StandardTestDispatcher(testScheduler)
        return GitHubAppUpdateRepository(
            InstalledBuild(installed, "foss", sdk = 36, abis = listOf("arm64-v8a")),
            UpdateConditions(AppInfo("2.9.1", installed, installer = installer), demo, { network }) { proxies },
            UpdateFeed(addresses, UpdateHttp(addresses, github::open), io),
            store(),
            clock,
            io,
            keepOnly = { kept += it?.versionName },
        )
    }

    /** The time is [now], which a test moves. */
    private val clock =
        object : WallClock {
            override fun now(): Instant = now

            override fun zone(): ZoneId = ZoneOffset.UTC

            override val minutes: SharedFlow<Instant> = MutableSharedFlow()
        }

    /** One for each test: a second DataStore on the same file is an error. */
    private var openStore: DataStoreAppUpdateStore? = null

    private fun TestScope.store(): DataStoreAppUpdateStore =
        openStore ?: DataStoreAppUpdateStore(
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder.root, "settings.preferences_pb") },
        ).also { openStore = it }

    @Test
    fun `the daily check finds an update, and the chat list tells of it`() =
        runTest {
            val updates = repository()

            updates.checkIfDue()

            val status = updates.status.first()
            assertEquals("2.10.0", status.update?.versionName)
            assertEquals("pingogram-2.10.0-arm64-v8a.apk", status.update?.file?.name)
            assertEquals(2, status.update?.notes?.size)
            assertEquals(now, status.lastCheckedAt)
            assertTrue(status.showsCard)
        }

    @Test
    fun `it asks once a day, and an hour after a failure`() =
        runTest {
            val updates = repository()
            updates.checkIfDue()
            updates.checkIfDue()
            now += Duration.ofHours(23)
            updates.checkIfDue()
            assertEquals(1, github.requests.size)

            now += Duration.ofHours(1)
            github.answer = { failure = IOException("offline") }
            updates.checkIfDue()
            now += Duration.ofMinutes(59)
            updates.checkIfDue()
            assertEquals(2, github.requests.size)

            now += Duration.ofMinutes(1)
            updates.checkIfDue()
            assertEquals(3, github.requests.size)
            // What it knew stays.
            assertEquals(
                "2.10.0",
                updates.status
                    .first()
                    .update
                    ?.versionName,
            )
        }

    @Test
    fun `a check deletes what was downloaded of other versions, a failed one nothing`() =
        runTest {
            val updates = repository()
            updates.check()
            github.answer = { failure = IOException("offline") }
            updates.check()
            assertEquals(listOf<String?>("2.10.0"), kept)

            github.answer = { body = updateJson("2.9.1", 2_090_100).toByteArray() }
            updates.check()
            assertEquals(listOf("2.10.0", null), kept)
        }

    @Test
    fun `by itself it asks only when it may, and that is no failed check`() =
        runTest {
            val updates = repository()

            network.networkStatus.value = NetworkStatus.Offline
            updates.checkIfDue()
            network.networkStatus.value = online
            proxies = behindProxy
            updates.checkIfDue()
            proxies = FakeProxyRepository()
            updates.setChecksDaily(false)
            updates.checkIfDue()
            assertEquals(0, github.requests.size)

            updates.setChecksDaily(true)
            updates.checkIfDue()
            assertEquals(1, github.requests.size)
        }

    @Test
    fun `by hand it always asks, and says what came of it`() =
        runTest {
            val updates = repository()
            proxies = behindProxy
            updates.setChecksDaily(false)

            assertEquals(AppUpdateCheck.Done, updates.check())
            assertEquals(AppUpdateCheck.Done, updates.check())
            // Found by hand with the switch off: the page shows it, the chat list doesn't.
            assertEquals(
                "2.10.0",
                updates.status
                    .first()
                    .update
                    ?.versionName,
            )
            assertFalse(updates.status.first().showsCard)

            github.answer = { failure = IOException("offline") }
            assertEquals(AppUpdateCheck.NoConnection, updates.check())
            github.answer = { code = 503 }
            assertEquals(AppUpdateCheck.Failed, updates.check())
            assertEquals(4, github.requests.size)
        }

    @Test
    fun `a release without this build's file is a failed check, not 'up to date'`() =
        runTest {
            val updates = repository()
            github.answer = { body = updateJson { put("files", JSONArray()) }.toByteArray() }

            assertEquals(AppUpdateCheck.Failed, updates.check())
            assertNull(updates.status.first().lastCheckedAt)
        }

    @Test
    fun `it is up to date with the newest version, and once the update is installed`() =
        runTest {
            val before = repository()
            before.check()

            assertNull(repository(installed = 2_100_000).status.first().update)

            val after = repository(installed = 2_100_000)
            assertEquals(AppUpdateCheck.Done, after.check())
            assertEquals(AppUpdateStatus(lastCheckedAt = now), after.status.first())
        }

    @Test
    fun `'Not now' hides this version for a week, and a newer one shows at once`() =
        runTest {
            val updates = repository()
            updates.check()
            updates.hideCard()
            assertFalse(updates.status.first().showsCard)
            assertEquals(
                "2.10.0",
                updates.status
                    .first()
                    .update
                    ?.versionName,
            )

            now += Duration.ofDays(6)
            assertFalse(updates.status.first().showsCard)

            github.answer = { body = updateJson("2.10.1", 2_100_100).toByteArray() }
            updates.checkIfDue()
            assertTrue(updates.status.first().showsCard)
            updates.hideCard()
            now += Duration.ofDays(7)
            assertTrue(updates.status.first().showsCard)
        }

    @Test
    fun `it does nothing in the demo or where another app updates Pingogram`() =
        runTest {
            val updates = repository()
            updates.check()

            updates.status.test {
                assertEquals("2.10.0", awaitItem().update?.versionName)
                demo.enter()
                assertEquals(AppUpdateStatus(), awaitItem())
            }
            assertFalse(updates.isActive.first())
            now += Duration.ofDays(2)
            updates.checkIfDue()
            demo.leave()

            val fromObtainium = repository(installer = "dev.imranr.obtainium")
            fromObtainium.checkIfDue()
            assertFalse(fromObtainium.isActive.first())
            assertEquals(AppUpdateStatus(), fromObtainium.status.first())
            assertEquals(1, github.requests.size)
        }

    @Test
    fun `two chat lists that show at once ask once`() =
        runTest {
            val updates = repository()

            launch { updates.checkIfDue() }
            launch { updates.checkIfDue() }
            testScheduler.advanceUntilIdle()

            assertEquals(1, github.requests.size)
        }
}
