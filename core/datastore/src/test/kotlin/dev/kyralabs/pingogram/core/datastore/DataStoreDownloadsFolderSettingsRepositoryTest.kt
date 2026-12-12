package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.SavedDownloadsFolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** [DataStoreDownloadsFolderSettingsRepository] on a real Preferences DataStore in a temporary file. */
class DataStoreDownloadsFolderSettingsRepositoryTest {
    @TempDir
    lateinit var directory: File

    private fun TestScope.dataStore(scope: CoroutineScope = backgroundScope): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(directory, "settings.preferences_pb") })

    @Test
    fun `keeps the chosen folder until Download-Pingogram is put back`() =
        runTest {
            val repository = DataStoreDownloadsFolderSettingsRepository(dataStore())

            repository.folder.test {
                assertNull(awaitItem())

                assertEquals(Outcome.Success(Unit), repository.setFolder(FOLDER))
                assertEquals(FOLDER, awaitItem())

                repository.setFolder(null)
                assertNull(awaitItem())
            }
        }

    @Test
    fun `a folder without its name reads as none`() =
        runTest {
            val store = dataStore()
            store.edit { it[stringPreferencesKey("downloads_folder.uri")] = FOLDER.treeUri }

            DataStoreDownloadsFolderSettingsRepository(store).folder.test { assertNull(awaitItem()) }
        }

    private companion object {
        val FOLDER = SavedDownloadsFolder("content://tree/primary%3AHoliday", "Holiday")
    }
}
