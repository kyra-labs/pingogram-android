package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem.Forward
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem.Pin
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem.Reactions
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

    @Test
    fun `the menu shows everything until the user switches something off`() =
        runTest {
            val repository = DataStoreMessageMenuSettingsRepository(dataStore())

            assertEquals(emptySet<MessageMenuItem>(), repository.switchedOff.first())
        }

    @Test
    fun `emits each switch as it is saved, and leaves the others as they are`() =
        runTest {
            val repository = DataStoreMessageMenuSettingsRepository(dataStore())
            repository.setStyle(FromBottom)

            repository.switchedOff.test {
                assertEquals(emptySet<MessageMenuItem>(), awaitItem())

                assertEquals(Outcome.Success(Unit), repository.setShown(Pin, shown = false))
                assertEquals(setOf(Pin), awaitItem())

                repository.setShown(Reactions, shown = false)
                assertEquals(setOf(Reactions, Pin), awaitItem())

                assertEquals(Outcome.Success(Unit), repository.setShown(Pin, shown = true))
                assertEquals(setOf(Reactions), awaitItem())
            }
            assertEquals(FromBottom, repository.style.first())
        }

    @Test
    fun `what is switched off survives the app process`() =
        runTest {
            val firstProcess = CoroutineScope(Job() + StandardTestDispatcher(testScheduler))
            DataStoreMessageMenuSettingsRepository(dataStore(firstProcess)).setShown(Forward, shown = false)
            firstProcess.coroutineContext[Job]?.cancelAndJoin()

            assertEquals(setOf(Forward), DataStoreMessageMenuSettingsRepository(dataStore()).switchedOff.first())
        }

    @Test
    fun `a name this version does not know switches nothing off, and stays for the version that does`() =
        runTest {
            val dataStore = dataStore()
            val key = stringSetPreferencesKey("chat.message_menu_off")
            dataStore.edit { it[key] = setOf("Juggle", "Pin") }
            val repository = DataStoreMessageMenuSettingsRepository(dataStore)

            assertEquals(setOf(Pin), repository.switchedOff.first())
            repository.setShown(Forward, shown = false)
            repository.setShown(Pin, shown = true)
            assertEquals(setOf("Juggle", "Forward"), dataStore.data.first()[key])
        }

    @Test
    fun `switches that cannot be read are all on, and saving one fails`() =
        runTest {
            val repository = DataStoreMessageMenuSettingsRepository(FailingDataStore())

            assertEquals(emptySet<MessageMenuItem>(), repository.switchedOff.first())
            val saved = repository.setShown(Pin, shown = false)
            assertTrue((saved as Outcome.Failure).error is DomainError.Unknown)
        }

    /** A settings file that can be neither read nor written, as on a failing disk. */
    private class FailingDataStore : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { throw IOException("Disk unavailable") }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            throw IOException("Disk full: ${transform(emptyPreferences()).asMap().size} keys not written")
    }
}
