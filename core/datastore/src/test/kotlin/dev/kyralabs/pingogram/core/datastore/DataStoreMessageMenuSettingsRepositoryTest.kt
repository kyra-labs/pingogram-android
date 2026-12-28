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
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle.FromBottom
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle.NextToMessage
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

/** [DataStoreMessageMenuSettingsRepository] on a real Preferences DataStore in a temporary file. */
class DataStoreMessageMenuSettingsRepositoryTest {
    @TempDir
    lateinit var directory: File

    private val file get() = File(directory, "settings.preferences_pb")

    private fun TestScope.dataStore(scope: CoroutineScope = backgroundScope): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })

    @Test
    fun `a message's actions open next to it until the user chooses the bottom`() =
        runTest { assertEquals(NextToMessage, DataStoreMessageMenuSettingsRepository(dataStore()).style.first()) }

    @Test
    fun `emits each change as it is saved`() =
        runTest {
            val repository = DataStoreMessageMenuSettingsRepository(dataStore())

            repository.style.test {
                assertEquals(NextToMessage, awaitItem())

                assertEquals(Outcome.Success(Unit), repository.setStyle(FromBottom))
                assertEquals(FromBottom, awaitItem())

                repository.setStyle(NextToMessage)
                assertEquals(NextToMessage, awaitItem())
            }
        }

    @Test
    fun `the choice survives the app process`() =
        runTest {
            val firstProcess = CoroutineScope(Job() + StandardTestDispatcher(testScheduler))
            DataStoreMessageMenuSettingsRepository(dataStore(firstProcess)).setStyle(FromBottom)
            firstProcess.coroutineContext[Job]?.cancelAndJoin()

            assertEquals(FromBottom, DataStoreMessageMenuSettingsRepository(dataStore()).style.first())
        }

    @Test
    fun `a choice this version does not know reads as next to the message`() =
        runTest {
            val dataStore = dataStore()
            dataStore.edit { it[stringPreferencesKey("chat.message_menu")] = "Sideways" }

            assertEquals(NextToMessage, DataStoreMessageMenuSettingsRepository(dataStore).style.first())
        }

    @Test
    fun `a choice that cannot be read is next to the message, and saving it fails`() =
        runTest {
            val repository = DataStoreMessageMenuSettingsRepository(FailingDataStore())

            assertEquals(NextToMessage, repository.style.first())
            val saved = repository.setStyle(FromBottom)
            assertTrue((saved as Outcome.Failure).error is DomainError.Unknown)
        }

    /** A settings file that can be neither read nor written, as on a failing disk. */
    private class FailingDataStore : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { throw IOException("Disk unavailable") }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            throw IOException("Disk full: ${transform(emptyPreferences()).asMap().size} keys not written")
    }
}
