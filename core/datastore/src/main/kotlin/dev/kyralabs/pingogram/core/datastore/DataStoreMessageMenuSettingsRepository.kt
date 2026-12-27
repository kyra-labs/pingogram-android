package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.domain.repository.MessageMenuSettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [MessageMenuSettingsRepository] in the app's settings, a Preferences DataStore ([SettingsDataStore]). A file that
 * cannot be read, a missing key and an unknown name read as next to the message.
 */
@Singleton
class DataStoreMessageMenuSettingsRepository
    @Inject
    constructor(
        @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
    ) : MessageMenuSettingsRepository {
        override val style: Flow<MessageMenuStyle> =
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .map { savedStyle(it[STYLE]) }
                .distinctUntilChanged()

        override suspend fun setStyle(style: MessageMenuStyle): Outcome<Unit> =
            try {
                dataStore.edit { it[STYLE] = style.name }
                Outcome.Success(Unit)
            } catch (error: IOException) {
                Outcome.Failure(DomainError.Unknown(code = 0, message = "Settings not saved: ${error.message}"))
            }
    }

private fun savedStyle(name: String?): MessageMenuStyle =
    MessageMenuStyle.entries.firstOrNull { it.name == name } ?: MessageMenuStyle.NextToMessage

// The key in the settings file, whose values are the styles' names; renaming either loses what users saved under it.
private val STYLE = stringPreferencesKey("chat.message_menu")
