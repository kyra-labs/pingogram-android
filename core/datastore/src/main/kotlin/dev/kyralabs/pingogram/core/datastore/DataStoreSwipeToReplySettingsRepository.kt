package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection
import dev.kyralabs.pingogram.core.domain.repository.SwipeToReplySettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [SwipeToReplySettingsRepository] in the app's settings, a Preferences DataStore ([SettingsDataStore]). A file that
 * cannot be read, a missing key and an unknown name read as toward the end.
 */
@Singleton
class DataStoreSwipeToReplySettingsRepository
    @Inject
    constructor(
        @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
    ) : SwipeToReplySettingsRepository {
        override val direction: Flow<SwipeToReplyDirection> =
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .map { savedDirection(it[DIRECTION]) }
                .distinctUntilChanged()

        override suspend fun setDirection(direction: SwipeToReplyDirection): Outcome<Unit> =
            try {
                dataStore.edit { it[DIRECTION] = direction.name }
                Outcome.Success(Unit)
            } catch (error: IOException) {
                Outcome.Failure(DomainError.Unknown(code = 0, message = "Settings not saved: ${error.message}"))
            }
    }

private fun savedDirection(name: String?): SwipeToReplyDirection =
    SwipeToReplyDirection.entries.firstOrNull { it.name == name } ?: SwipeToReplyDirection.TowardEnd

// The key in the settings file, whose values are the directions' names; renaming either loses what users saved under it.
private val DIRECTION = stringPreferencesKey("chat.swipe_to_reply")
