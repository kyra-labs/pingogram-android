package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import dev.kyralabs.pingogram.core.common.result.Outcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.time.Instant

/** [DataStoreAppUpdateStore] on a real Preferences DataStore in a temporary file. */
class DataStoreAppUpdateStoreTest {
    @TempDir
    lateinit var directory: File

    private val now = Instant.parse("2027-01-05T09:41:00Z")

    private fun TestScope.dataStore(scope: CoroutineScope = backgroundScope): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(directory, "settings.preferences_pb") })

    @Test
    fun `checks daily and knows nothing until something is saved`() =
        runTest { assertEquals(AppUpdateRecord(), DataStoreAppUpdateStore(dataStore()).record.first()) }

    @Test
    fun `everything survives the app process`() =
        runTest {
            val firstProcess = CoroutineScope(Job() + StandardTestDispatcher(testScheduler))
            with(DataStoreAppUpdateStore(dataStore(firstProcess))) {
                assertEquals(Outcome.Success(Unit), setChecksDaily(false))
                saveCheck(now, "release")
                saveFailure(now.plusSeconds(60))
                hideCard(2_100_000, now.plusSeconds(120))
            }
            firstProcess.coroutineContext[Job]?.cancelAndJoin()

            assertEquals(
                AppUpdateRecord(
                    checksDaily = false,
                    lastCheckedAt = now,
                    lastFailedAt = now.plusSeconds(60),
                    release = "release",
                    hiddenVersionCode = 2_100_000,
                    hiddenUntil = now.plusSeconds(120),
                ),
                DataStoreAppUpdateStore(dataStore()).record.first(),
            )
        }

    @Test
    fun `an answer ends the failure before it, and takes back a release that is no longer newer`() =
        runTest {
            val store = DataStoreAppUpdateStore(dataStore())
            store.saveCheck(now, "release")
            store.saveFailure(now)

            store.saveCheck(now.plusSeconds(60), release = null)

            assertEquals(AppUpdateRecord(lastCheckedAt = now.plusSeconds(60)), store.record.first())
        }

    @Test
    fun `only the switch goes into backups`() {
        assertTrue(isBackedUp("updates.checks_daily"))
        listOf("last_checked", "last_failed", "release", "card_hidden_version", "card_hidden_until").forEach {
            assertFalse(isBackedUp("updates.$it"), it)
        }
    }

    @Test
    fun `a file that cannot be read or written is no crash`() =
        runTest {
            val broken =
                object : DataStore<Preferences> {
                    override val data = flow<Preferences> { throw IOException("broken") }

                    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                        throw IOException("broken")
                }
            val store = DataStoreAppUpdateStore(broken)

            assertEquals(AppUpdateRecord(), store.record.first())
            assertTrue(store.setChecksDaily(false) is Outcome.Failure)
        }
}
