package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection.Off
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection.TowardEnd
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection.TowardStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException

/** [DataStoreSwipeToReplySettingsRepository] on a real Preferences DataStore in a temporary file. */
class DataStoreSwipeToReplySettingsRepositoryTest {
    @TempDir
    lateinit var directory: File

    private val file get() = File(directory, "settings.preferences_pb")

    private fun TestScope.dataStore(scope: CoroutineScope = backgroundScope): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })

    @Test
    fun `a message is swiped toward the end until the user chooses otherwise`() =
        runTest { assertEquals(TowardEnd, DataStoreSwipeToReplySettingsRepository(dataStore()).direction.first()) }

    @Test
    fun `emits each change as it is saved`() =
        runTest {
            val repository = DataStoreSwipeToReplySettingsRepository(dataStore())

            repository.direction.test {
                assertEquals(TowardEnd, awaitItem())

                assertEquals(Outcome.Success(Unit), repository.setDirection(TowardStart))
                assertEquals(TowardStart, awaitItem())

                repository.setDirection(Off)
                assertEquals(Off, awaitItem())

                repository.setDirection(TowardEnd)
                assertEquals(TowardEnd, awaitItem())
            }
        }

    @Test
    fun `the choice survives the app process`() =
        runTest {
            val firstProcess = CoroutineScope(Job() + StandardTestDispatcher(testScheduler))
            DataStoreSwipeToReplySettingsRepository(dataStore(firstProcess)).setDirection(TowardStart)
            firstProcess.coroutineContext[Job]?.cancelAndJoin()

            assertEquals(TowardStart, DataStoreSwipeToReplySettingsRepository(dataStore()).direction.first())
        }

    @Test
    fun `a choice this version does not know reads as toward the end`() =
        runTest {
            val dataStore = dataStore()
            dataStore.edit { it[stringPreferencesKey("chat.swipe_to_reply")] = "Sideways" }

            assertEquals(TowardEnd, DataStoreSwipeToReplySettingsRepository(dataStore).direction.first())
        }

    @Test
    fun `a choice that cannot be read is toward the end, and saving it fails`() =
        runTest {
            val repository = DataStoreSwipeToReplySettingsRepository(FailingDataStore())

            assertEquals(TowardEnd, repository.direction.first())
            val saved = repository.setDirection(TowardStart)
            assertTrue((saved as Outcome.Failure).error is DomainError.Unknown)
        }

    /** A settings file that can be neither read nor written, as on a failing disk. */
    private class FailingDataStore : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { throw IOException("Disk unavailable") }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            throw IOException("Disk full: ${transform(emptyPreferences()).asMap().size} keys not written")
    }
}
