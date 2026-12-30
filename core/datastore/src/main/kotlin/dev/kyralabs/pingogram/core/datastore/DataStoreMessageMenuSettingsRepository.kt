package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.domain.repository.MessageMenuSettingsRepository
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [MessageMenuSettingsRepository] in the app's settings, a Preferences DataStore ([SettingsDataStore]). A file that
 * cannot be read, a missing key and an unknown name read as next to the message, with nothing switched off. What is
 * switched off is stored, not what shows, so an action added later shows at first.
 */
@Singleton
class DataStoreMessageMenuSettingsRepository
    @Inject
    constructor(
        @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
    ) : MessageMenuSettingsRepository {
        override val style: Flow<MessageMenuStyle> = saved { savedStyle(it[STYLE]) }

        override val switchedOff: Flow<ImmutableSet<MessageMenuItem>> =
            saved { preferences ->
                val names = preferences[SWITCHED_OFF].orEmpty()
                MessageMenuItem.entries.filter { it.name in names }.toImmutableSet()
            }

        override suspend fun setStyle(style: MessageMenuStyle): Outcome<Unit> = write { it[STYLE] = style.name }

        // Names this version does not know stay: a later one saved them.
        override suspend fun setShown(
            item: MessageMenuItem,
            shown: Boolean,
        ): Outcome<Unit> =
            write { preferences ->
                val names = preferences[SWITCHED_OFF].orEmpty()
                preferences[SWITCHED_OFF] = if (shown) names - item.name else names + item.name
            }

        private fun <T> saved(read: (Preferences) -> T): Flow<T> =
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .map(read)
                .distinctUntilChanged()

        private suspend fun write(change: (MutablePreferences) -> Unit): Outcome<Unit> =
            try {
                dataStore.edit(change)
                Outcome.Success(Unit)
            } catch (error: IOException) {
                Outcome.Failure(DomainError.Unknown(code = 0, message = "Settings not saved: ${error.message}"))
            }
    }

private fun savedStyle(name: String?): MessageMenuStyle =
    MessageMenuStyle.entries.firstOrNull { it.name == name } ?: MessageMenuStyle.NextToMessage

// The keys in the settings file, whose values are the styles' and the items' names; renaming any loses what users saved
// under it.
private val STYLE = stringPreferencesKey("chat.message_menu")
private val SWITCHED_OFF = stringSetPreferencesKey("chat.message_menu_off")
