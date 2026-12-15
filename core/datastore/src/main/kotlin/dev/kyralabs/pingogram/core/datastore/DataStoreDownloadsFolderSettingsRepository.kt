package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.SavedDownloadsFolder
import dev.kyralabs.pingogram.core.domain.repository.DownloadsFolderSettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [DownloadsFolderSettingsRepository] in the app's settings file ([SettingsDataStore]), under keys that never go into a
 * backup ([LeftOutSettings]). A folder without its name, or a file that cannot be read, reads as none.
 */
@Singleton
class DataStoreDownloadsFolderSettingsRepository
    @Inject
    constructor(
        @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
    ) : DownloadsFolderSettingsRepository {
        override val folder: Flow<SavedDownloadsFolder?> =
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .map { preferences ->
                    val treeUri = preferences[FOLDER_URI]
                    val name = preferences[FOLDER_NAME]
                    if (treeUri != null && name != null) SavedDownloadsFolder(treeUri, name) else null
                }.distinctUntilChanged()

        override suspend fun setFolder(folder: SavedDownloadsFolder?): Outcome<Unit> =
            try {
                dataStore.edit {
                    if (folder == null) {
                        it.remove(FOLDER_URI)
                        it.remove(FOLDER_NAME)
                    } else {
                        it[FOLDER_URI] = folder.treeUri
                        it[FOLDER_NAME] = folder.name
                    }
                }
                Outcome.Success(Unit)
            } catch (error: IOException) {
                Outcome.Failure(DomainError.Unknown(code = 0, message = "Downloads folder not saved: ${error.message}"))
            }
    }

// The keys in the settings file; renaming one loses what users saved under it.
private val FOLDER_URI = stringPreferencesKey("downloads_folder.uri")
private val FOLDER_NAME = stringPreferencesKey("downloads_folder.name")
